package com.example

import android.app.Application
import android.os.Looper
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import com.example.domain.wake.QuickActivationHelper
import com.example.ui.history.ConversationHistoryOrganizer
import com.example.ui.history.HistoryDateBucket
import com.example.ui.navigation.YuzinDestination
import com.example.ui.navigation.YuzinNavigationShell
import com.example.ui.screens.HistoryScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase28_3NavigationAndHistoryTest {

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
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private suspend fun seedCompletedOnboarding(themeMode: String = "DARK") {
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                isOnboardingCompleted = true,
                themeMode = themeMode
            )
        )
    }

    private suspend fun insertSessionWithMessages(
        sessionId: String,
        title: String,
        summary: String = "",
        lastUpdated: Long = System.currentTimeMillis(),
        messages: List<Pair<String, String>> = emptyList()
    ) {
        db.conversationDao().insertSession(
            ConversationSession(
                sessionId = sessionId,
                title = title,
                summary = summary,
                lastUpdated = lastUpdated,
                ownerId = "local_user"
            )
        )
        messages.forEachIndexed { index, (sender, text) ->
            db.conversationDao().insertMessage(
                ConversationMessage(
                    sessionId = sessionId,
                    sender = sender,
                    text = text,
                    timestamp = lastUpdated - (messages.size - index) * 1000L,
                    ownerId = "local_user"
                )
            )
        }
    }

    @Test
    fun `01 compact drawer opens smoothly via history button and closes cleanly preserving active session`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        insertSessionWithMessages("s_active", "Morning Planning", lastUpdated = now)
        insertSessionWithMessages("s_other", "Travel Checklist", lastUpdated = now - 60_000L)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_active")

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("adaptive_navigation_rail").assertCountEquals(0)
        composeRule.onNodeWithTag("history_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_brand_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_active").assertIsDisplayed()

        composeRule.onNodeWithTag("drawer_close_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("s_active", vm.currentSessionId.value)
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w700dp-h900dp")
    fun `02 medium breakpoint renders NavigationRail alongside toggleable history drawer`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_med", "Tablet Planning Session")

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_chat_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tools_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_memories_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_voice_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_settings_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)

        composeRule.onNodeWithTag("rail_drawer_toggle_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_med").assertIsDisplayed()

        composeRule.onNodeWithTag("drawer_close_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1000dp-h800dp")
    fun `03 expanded breakpoint shows permanent drawer that collapses to NavigationRail and reopens`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_exp", "Architecture Review")

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_exp").assertIsDisplayed()

        // Collapse expanded permanent drawer
        composeRule.onNodeWithTag("drawer_close_btn").performClick()
        awaitCondition { !vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()

        // Reopen from rail toggle button
        composeRule.onNodeWithTag("rail_drawer_toggle_btn").performClick()
        awaitCondition { vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
    }

    @Test
    fun `04 organizer handles untitled fallback long titles deduplication and timezone date buckets`() {
        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 15, 1, 30, 0) // 1:30 AM local
            set(Calendar.MILLISECOND, 0)
        }
        val now = nowCal.timeInMillis

        val todayTs = now - 30 * 60_000L // 1:00 AM today
        val yesterdayTs = now - 3 * 60 * 60_000L // 10:30 PM yesterday (crossed midnight)
        val prev7Ts = now - 4L * 24 * 60 * 60_000L
        val prev30Ts = now - 16L * 24 * 60 * 60_000L
        val olderTs = now - 45L * 24 * 60 * 60_000L

        assertEquals(HistoryDateBucket.TODAY, ConversationHistoryOrganizer.classifyTimestamp(todayTs, now, tz))
        assertEquals(HistoryDateBucket.YESTERDAY, ConversationHistoryOrganizer.classifyTimestamp(yesterdayTs, now, tz))
        assertEquals(HistoryDateBucket.PREVIOUS_7_DAYS, ConversationHistoryOrganizer.classifyTimestamp(prev7Ts, now, tz))
        assertEquals(HistoryDateBucket.PREVIOUS_30_DAYS, ConversationHistoryOrganizer.classifyTimestamp(prev30Ts, now, tz))
        assertEquals(HistoryDateBucket.OLDER, ConversationHistoryOrganizer.classifyTimestamp(olderTs, now, tz))

        val longTitle = "Very Long Conversation Title ".repeat(6).trim()
        val sessions = listOf(
            ConversationSession(sessionId = "s1", title = "   ", lastUpdated = todayTs),
            ConversationSession(sessionId = "s1", title = "Duplicate copy ignored", lastUpdated = todayTs - 1000L),
            ConversationSession(sessionId = "s2", title = longTitle, lastUpdated = yesterdayTs),
            ConversationSession(sessionId = "s3", title = "Recent 7", lastUpdated = prev7Ts),
            ConversationSession(sessionId = "s4", title = "Recent 30", lastUpdated = prev30Ts),
            ConversationSession(sessionId = "s5", title = "Archive", lastUpdated = olderTs),
            ConversationSession(sessionId = "s_del", title = "Deleted", lastUpdated = todayTs, isDeleted = true)
        )

        val groups = ConversationHistoryOrganizer.organize(
            sessions = sessions,
            pinnedSessionIds = setOf("s5"),
            nowMillis = now,
            timeZone = tz
        )

        assertEquals(listOf("PINNED", "TODAY", "YESTERDAY", "PREVIOUS_7_DAYS", "PREVIOUS_30_DAYS"), groups.map { it.id })
        val allEntries = groups.flatMap { it.entries }
        assertEquals(5, allEntries.size)
        assertEquals(listOf("s5", "s1", "s2", "s3", "s4"), allEntries.map { it.session.sessionId })
        assertEquals(ConversationHistoryOrganizer.UNTITLED_FALLBACK, groups[1].entries.first().displayTitle)
        assertEquals(longTitle, groups[2].entries.first().displayTitle)
    }

    @Test
    fun `05 async debounced search matches title summary and message text while preserving active session`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        insertSessionWithMessages("s_title", "Kotlin Coroutines Guide", lastUpdated = now)
        insertSessionWithMessages("s_summary", "Weekly Notes", summary = "Grocery and espresso beans budget", lastUpdated = now - 10_000L)
        insertSessionWithMessages(
            sessionId = "s_msg",
            title = "Random Chat",
            lastUpdated = now - 20_000L,
            messages = listOf("user" to "Can you explain aurora borealis spectroscopy?")
        )

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_title")

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }

        // 1. Search by message text
        composeRule.onNodeWithTag("drawer_search_input").performTextInput("spectroscopy")
        awaitCondition {
            val entries = vm.historyUiState.value.groups.flatMap { it.entries }
            !vm.historyUiState.value.isSearching &&
                entries.size == 1 &&
                entries.first().session.sessionId == "s_msg"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_session_item_s_msg").assertIsDisplayed()
        composeRule.onAllNodesWithTag("drawer_session_item_s_title").assertCountEquals(0)

        // 2. Clear and search by summary
        composeRule.onNodeWithTag("drawer_search_clear_btn").performClick()
        awaitCondition { vm.historyUiState.value.query.isEmpty() && vm.historyUiState.value.groups.flatMap { it.entries }.size >= 3 }

        composeRule.onNodeWithTag("drawer_search_input").performTextInput("espresso")
        awaitCondition {
            val entries = vm.historyUiState.value.groups.flatMap { it.entries }
            !vm.historyUiState.value.isSearching &&
                entries.size == 1 &&
                entries.first().session.sessionId == "s_summary"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_session_item_s_summary").assertIsDisplayed()
        assertEquals("s_title", vm.currentSessionId.value)
    }

    @Test
    fun `06 empty state and empty search state show helpful actions and recover cleanly`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        // Soft-clear all sessions to verify pure empty state
        db.conversationDao().clearAllSessions()

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.totalSessionCount == 0 }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No conversations yet").assertIsDisplayed()

        // Seed one session then trigger unmatched search
        insertSessionWithMessages("s_one", "Project Atlas")
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_search_input").performTextInput("nonexistent_xyz_987")
        awaitCondition {
            !vm.historyUiState.value.isSearching && vm.historyUiState.value.groups.isEmpty() && vm.historyUiState.value.query == "nonexistent_xyz_987"
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_search_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_search_empty_clear_btn").assertIsDisplayed().performClick()
        awaitCondition { vm.historyUiState.value.query.isEmpty() && vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_session_item_s_one").assertIsDisplayed()
    }

    @Test
    fun `07 rename flow persists in Room preserves sessionId and rejects blank input`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val originalUpdated = System.currentTimeMillis() - 12_000L
        insertSessionWithMessages("s_rename", "Old Draft Name", lastUpdated = originalUpdated)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_session_menu_s_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_action_rename_s_rename").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("rename_session_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("rename_session_input").performTextClearance()
        composeRule.onNodeWithTag("rename_session_input").performTextInput("   ")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_session_confirm_btn").assertIsNotEnabled()

        composeRule.onNodeWithTag("rename_session_input").performTextClearance()
        composeRule.onNodeWithTag("rename_session_input").performTextInput("Sprint Roadmap 2026")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_session_confirm_btn").performClick()

        awaitCondition { repository.getSessionByIdSync("s_rename")?.title == "Sprint Roadmap 2026" }
        composeRule.waitForIdle()

        val updated = repository.getSessionByIdSync("s_rename")
        assertNotNull(updated)
        assertEquals("Sprint Roadmap 2026", updated?.title)
        assertEquals(originalUpdated, updated?.lastUpdated)
        composeRule.onNodeWithTag("drawer_session_item_s_rename")
            .assertIsDisplayed()
            .assertTextContains("Sprint Roadmap 2026", substring = true)
    }

    @Test
    fun `08 delete flow removes target conversation leaves others intact and safely switches active session`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        insertSessionWithMessages("s_del_active", "Active To Delete", lastUpdated = now)
        insertSessionWithMessages("s_keep", "Remaining Backup Chat", lastUpdated = now - 5_000L)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_del_active")

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_session_menu_s_del_active").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_action_delete_s_del_active").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delete_session_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_session_confirm_btn").performClick()

        awaitCondition {
            repository.getSessionByIdSync("s_del_active") == null &&
                vm.currentSessionId.value != "s_del_active" &&
                vm.currentSessionId.value.isNotBlank()
        }
        composeRule.waitForIdle()

        assertNull(repository.getSessionByIdSync("s_del_active"))
        assertNotNull(repository.getSessionByIdSync("s_keep"))
        assertTrue(vm.currentSessionId.value.isNotBlank())
        composeRule.onAllNodesWithTag("drawer_session_item_s_del_active").assertCountEquals(0)
        composeRule.onNodeWithTag("drawer_session_item_s_keep").assertIsDisplayed()
    }

    @Test
    fun `09 pin and unpin moves conversation to Pinned without duplication and persists in DataStore`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        insertSessionWithMessages("s_pin_target", "Pinned Design Notes", lastUpdated = now - 3L * 24 * 60 * 60_000L)
        insertSessionWithMessages("s_normal", "Regular Chat", lastUpdated = now)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        // Pin s_pin_target
        composeRule.onNodeWithTag("drawer_session_menu_s_pin_target").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_action_pin_s_pin_target").performClick()

        awaitCondition {
            vm.historyUiState.value.groups.any { it.isPinnedGroup && it.entries.any { e -> e.session.sessionId == "s_pin_target" } }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_pinned_section_header").assertIsDisplayed()
        composeRule.onAllNodesWithTag("drawer_session_item_s_pin_target").assertCountEquals(1)
        val persistedPins = ConversationPreferencesStore.getInstance(app).pinnedSessionIds("local_user").first()
        assertTrue("s_pin_target" in persistedPins)

        // Unpin s_pin_target
        composeRule.onNodeWithTag("drawer_session_menu_s_pin_target").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_action_pin_s_pin_target").performClick()

        awaitCondition {
            vm.historyUiState.value.groups.none { it.isPinnedGroup }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("drawer_pinned_section_header").assertCountEquals(0)
        composeRule.onAllNodesWithTag("drawer_session_item_s_pin_target").assertCountEquals(1)
    }

    @Test
    fun `10 new chat deduplicates empty session taps creates fresh session when populated and preserves history`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        val initialId = vm.currentSessionId.value
        val countBefore = repository.allSessions.first().size

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()

        // Repeated New Chat tap on an empty session should NOT spawn duplicates
        composeRule.onNodeWithTag("drawer_new_chat_btn").performClick()
        composeRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(80L, TimeUnit.MILLISECONDS)
        assertEquals(initialId, vm.currentSessionId.value)
        assertEquals(countBefore, repository.allSessions.first().size)

        // Now populate initialId and tap New Chat again
        repository.insertMessage(initialId, "user", "Hello Yuzin, remember this session!")
        vm.updateComposerText("Draft text to clear")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_new_chat_btn").performClick()
        awaitCondition { vm.currentSessionId.value != initialId }
        composeRule.waitForIdle()

        val newId = vm.currentSessionId.value
        assertNotEquals(initialId, newId)
        assertEquals("", vm.composerText.value)
        assertNotNull(repository.getSessionByIdSync(initialId))
        assertTrue(repository.hasMessagesInSession(initialId))
    }

    @Test
    fun `11 active conversation highlighting and full message restoration work when switching sessions`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        insertSessionWithMessages(
            sessionId = "s_alpha",
            title = "Alpha Astronomy",
            lastUpdated = now,
            messages = listOf("user" to "Explain neutron stars", "yuzin" to "Neutron stars are ultra-dense stellar remnants.")
        )
        insertSessionWithMessages(
            sessionId = "s_beta",
            title = "Beta Cooking",
            lastUpdated = now - 10_000L,
            messages = listOf("user" to "Give me a sourdough starter ratio", "yuzin" to "Use 1:2:2 starter to water and flour.")
        )

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_alpha")
        awaitCondition { vm.messages.value.any { it.text.contains("neutron", ignoreCase = true) } }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_session_active_badge_s_alpha", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_beta").performClick()

        awaitCondition {
            vm.currentSessionId.value == "s_beta" &&
                vm.messages.value.any { it.text.contains("sourdough", ignoreCase = true) }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Give me a sourdough starter ratio").assertIsDisplayed()

        // Reopen drawer and confirm active badge switched to s_beta
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_session_active_badge_s_beta", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("drawer_session_active_badge_s_alpha", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `12 back button closes open drawer first and preserves multi-step navigation backstack`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // 1. Open drawer, press system Back -> closes drawer and stays on Chat
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()

        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()

        // 2. Navigate Chat -> Settings -> Advanced Studio -> Diagnostics -> Back -> Advanced Studio -> Back -> Settings -> Back -> Chat
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_advanced_studio"))
        composeRule.onNodeWithTag("settings_item_advanced_studio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_diagnostics_entry").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_studio_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()
    }

    @Test
    fun `13 deep links Talk to Yuzin Open Briefing and Followup Notification route cleanly and close drawer`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_followup_src", "Follow-up Target Session")
        val checkInId = db.followUpDao().insertFollowUp(
            ProactiveFollowUp(
                title = "Dentist appointment",
                normalizedKey = "dentist_appointment",
                contextSnippet = "How did your dentist appointment go?",
                category = "GENERAL",
                suggestedTimeEpochMillis = System.currentTimeMillis(),
                status = "APPROVED",
                isUserApproved = true,
                sourceSessionId = "s_followup_src",
                ownerId = "local_user"
            )
        )

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // Open drawer, then trigger ACTION_OPEN_BRIEFING
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        vm.handleQuickActivationIntent(action = ProactiveManager.ACTION_OPEN_BRIEFING)
        awaitCondition { vm.requestedActionsTab.value == "PROACTIVE" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("actions_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Phone Actions & Tools").assertIsDisplayed()

        // Trigger ACTION_TALK_TO_YUZIN -> routes back to Chat
        vm.handleQuickActivationIntent(action = QuickActivationHelper.ACTION_TALK_TO_YUZIN)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()

        // Trigger FollowUp notification -> routes to Chat and loads sourceSessionId
        vm.handleQuickActivationIntent(action = ProactiveManager.ACTION_OPEN_FOLLOWUP_CHAT)
        vm.onFollowUpNotificationOpened(checkInId, "s_followup_src")
        awaitCondition {
            vm.currentSessionId.value == "s_followup_src" &&
                vm.messages.value.any { it.text.contains("dentist appointment", ignoreCase = true) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()
    }

    @Test
    fun `14 drawer renders official brand logo cleanly across Light Dark and reduced motion modes`() = runBlocking<Unit> {
        seedCompletedOnboarding(themeMode = "LIGHT")
        insertSessionWithMessages("s_theme", "Theme Verification Chat", summary = "Light & Dark mode contrast")

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        // Light mode + reduced motion
        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                YuzinApp(viewModel = vm)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_brand_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_account_card").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_settings_btn").assertIsDisplayed()

        // Switch profile to DARK theme
        vm.setThemeMode("DARK")
        awaitCondition { vm.userProfile.value.themeMode == "DARK" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_brand_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_theme").assertIsDisplayed()
    }

    @Test
    fun `15 existing HistoryScreen testTags and drawer quick destination chips preserve regression compatibility`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_hist", "History Tag Test")
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        var selectedNavigated = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                HistoryScreen(
                    viewModel = vm,
                    onBack = {},
                    onSessionSelected = { selectedNavigated = true }
                )
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Conversation History").assertIsDisplayed()
        composeRule.onNodeWithTag("history_back_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("history_start_new_chat").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_session_item_s_hist").assertIsDisplayed()

        composeRule.onNodeWithTag("history_start_new_chat").performClick()
        composeRule.waitForIdle()
        assertTrue(selectedNavigated)
    }
}
