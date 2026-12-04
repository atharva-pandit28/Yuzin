package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveManager
import com.example.ui.navigation.YuzinNavigationShell
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
@Config(sdk = [36], qualifiers = "w1200dp-h900dp")
class YuzinPhase28_3_1RemediationTest {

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

    private suspend fun seedCompletedOnboarding(ownerId: String = "local_user") {
        repository.saveUserProfile(
            UserProfile(
                ownerId = ownerId,
                isOnboardingCompleted = true,
                themeMode = "DARK"
            )
        )
    }

    private suspend fun insertSessionWithMessages(
        sessionId: String,
        title: String,
        summary: String = "",
        ownerId: String = "local_user",
        lastUpdated: Long = System.currentTimeMillis(),
        messages: List<Pair<String, String>> = emptyList()
    ) {
        db.conversationDao().insertSession(
            ConversationSession(
                sessionId = sessionId,
                title = title,
                summary = summary,
                lastUpdated = lastUpdated,
                ownerId = ownerId
            )
        )
        messages.forEachIndexed { index, (sender, text) ->
            db.conversationDao().insertMessage(
                ConversationMessage(
                    sessionId = sessionId,
                    sender = sender,
                    text = text,
                    timestamp = lastUpdated - (messages.size - index) * 1000L,
                    ownerId = ownerId
                )
            )
        }
    }

    @Test
    fun `01 expanded history button toggles and reopens persistent sidebar without pushing duplicate HistoryScreen`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_exp_a", "Expanded Session Alpha", lastUpdated = System.currentTimeMillis())
        insertSessionWithMessages("s_exp_b", "Expanded Session Beta", lastUpdated = System.currentTimeMillis() - 5_000L)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_exp_a")

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.width(1000.dp).fillMaxHeight()) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }
        composeRule.waitForIdle()

        // Sidebar initially visible on Expanded
        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()

        // Selecting a session in persistent Expanded sidebar keeps it open
        composeRule.onNodeWithTag("drawer_session_item_s_exp_b").performClick()
        awaitCondition { vm.currentSessionId.value == "s_exp_b" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onAllNodesWithText("Conversation History").assertCountEquals(0)

        // Clicking ChatScreen history_button toggles/collapses persistent sidebar WITHOUT pushing HistoryScreen
        composeRule.onNodeWithTag("history_button").assertIsDisplayed().performClick()
        awaitCondition { !vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()
        composeRule.onAllNodesWithText("Conversation History").assertCountEquals(0)

        // Clicking ChatScreen history_button while collapsed reopens persistent sidebar cleanly
        composeRule.onNodeWithTag("history_button").assertIsDisplayed().performClick()
        awaitCondition { vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
        composeRule.onAllNodesWithText("Conversation History").assertCountEquals(0)
        assertEquals("s_exp_b", vm.currentSessionId.value)
    }

    @Test
    fun `02 breakpoint transitions Compact Medium Expanded preserve route session scroll and avoid unexpected modal popups`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        val now = System.currentTimeMillis()
        val manyMessages = (1..24).map { idx ->
            (if (idx % 2 == 1) "user" else "yuzin") to "Scrollable message marker #$idx for resize verification"
        }
        insertSessionWithMessages(
            sessionId = "s_resize_keep",
            title = "Resize Preservation Session",
            lastUpdated = now,
            messages = manyMessages
        )

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_resize_keep")
        awaitCondition { vm.messages.value.size == 24 }

        var containerWidthDp by mutableStateOf(411.dp)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.width(containerWidthDp).fillMaxHeight()) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_transcript_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scrollable message marker #1 for resize verification").assertIsDisplayed()

        // 1. Compact -> Medium -> Expanded -> Medium -> Compact: scroll offset & active session preserved (movableContentOf)
        composeRule.runOnUiThread { containerWidthDp = 700.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithText("Scrollable message marker #1 for resize verification").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 1000.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permanent_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("Scrollable message marker #1 for resize verification").assertIsDisplayed()

        // Shrinking Expanded -> Medium -> Compact must NOT unexpectedly open a modal overlay covering Chat
        composeRule.runOnUiThread { containerWidthDp = 700.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 411.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scrollable message marker #1 for resize verification").assertIsDisplayed()
        assertEquals("s_resize_keep", vm.currentSessionId.value)

        // 2. Navigate to Settings in Compact, resize Compact -> Medium -> Expanded -> Compact: route stays SETTINGS
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 700.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 1000.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 411.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()
        assertEquals("s_resize_keep", vm.currentSessionId.value)
    }

    @Test
    fun `03 transient modal drawer does not overwrite durable expanded preference and survives repeated Compact Medium resizes`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_pref", "Preference Isolation Session")

        val prefs = ConversationPreferencesStore.getInstance(app)
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

        var containerWidthDp by mutableStateOf(1000.dp)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.width(containerWidthDp).fillMaxHeight()) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()
        awaitCondition { vm.historyUiState.value.groups.isNotEmpty() }

        // User explicitly collapses Expanded sidebar -> durable DataStore becomes false
        composeRule.onNodeWithTag("drawer_close_btn").performClick()
        awaitCondition { !vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()
        assertFalse(prefs.isExpandedDrawerVisible.first())

        // Resize to Compact and open/close transient modal repeatedly -> DataStore expanded_drawer_visible remains false!
        composeRule.runOnUiThread { containerWidthDp = 411.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()
        assertFalse(prefs.isExpandedDrawerVisible.first())

        // Repeated Compact <-> Medium resizing while modal is open keeps drawer open cleanly
        composeRule.runOnUiThread { containerWidthDp = 700.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()

        composeRule.runOnUiThread { containerWidthDp = 411.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_drawer_content").assertIsDisplayed()

        // Close transient modal, return to Expanded -> durable collapsed preference is respected!
        composeRule.onNodeWithTag("drawer_close_btn").performClick()
        composeRule.waitForIdle()
        assertFalse(prefs.isExpandedDrawerVisible.first())

        composeRule.runOnUiThread { containerWidthDp = 1000.dp }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
    }

    @Test
    fun `04 configuration change state restoration preserves active destination session and collapsed expanded sidebar`() = runBlocking<Unit> {
        seedCompletedOnboarding()
        insertSessionWithMessages("s_restore", "Config Change Session")

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }
        vm.selectSession("s_restore")

        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                Box(modifier = Modifier.width(1000.dp).fillMaxHeight()) {
                    YuzinNavigationShell(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        // Collapse Expanded sidebar and navigate to Settings before simulated config change
        composeRule.onNodeWithTag("drawer_close_btn").performClick()
        awaitCondition { !vm.isExpandedDrawerVisible.value }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rail_settings_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()

        // Trigger Android savedInstanceState restoration
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_screen_title").assertIsDisplayed()
        composeRule.onAllNodesWithTag("permanent_navigation_drawer").assertCountEquals(0)
        composeRule.onNodeWithTag("adaptive_navigation_rail").assertIsDisplayed()
        assertEquals("s_restore", vm.currentSessionId.value)
    }

    @Test
    fun `05 history search and pins are strictly owner scoped and operate cleanly offline in Room`() = runBlocking<Unit> {
        seedCompletedOnboarding(ownerId = "local_user")
        val now = System.currentTimeMillis()
        insertSessionWithMessages(
            sessionId = "s_guest_secret",
            title = "Guest Obsidian Note",
            ownerId = "local_user",
            lastUpdated = now,
            messages = listOf("user" to "Local guest keyword pineapple")
        )
        insertSessionWithMessages(
            sessionId = "s_owner_b",
            title = "Account B Quarterly Plan",
            ownerId = "uid_account_b",
            lastUpdated = now - 2_000L,
            messages = listOf("user" to "Synced cloud keyword telescope")
        )

        val vm = newViewModel()
        val collectorJob = launch { vm.historyUiState.collect {} }
        try {
            awaitCondition { vm.userProfile.value.isOnboardingCompleted && vm.currentSessionId.value.isNotBlank() }

            // Force offline mode to verify offline-first Room history access & search
            vm.cloudSyncEngine.setNetworkOnlineForTest(false)
            vm.togglePinSession("s_guest_secret")
            awaitCondition { vm.historyUiState.value.groups.any { it.isPinnedGroup } }

            // Guest only sees Guest sessions (never uid_account_b)
            val guestSessionIds = vm.historyUiState.value.groups.flatMap { it.entries }.map { it.session.sessionId }
            assertTrue("s_guest_secret" in guestSessionIds)
            assertFalse("s_owner_b" in guestSessionIds)

            // Search under Guest for uid_account_b keyword returns 0 results
            vm.updateHistorySearch("telescope")
            awaitCondition { !vm.historyUiState.value.isSearching && vm.historyUiState.value.query == "telescope" }
            assertTrue(vm.historyUiState.value.groups.isEmpty())

            // Cross-owner rename rejection check
            assertFalse(vm.repository.renameSession("s_owner_b", "Hijacked Title"))
            assertEquals("Account B Quarterly Plan", vm.repository.getSessionByIdSync("s_owner_b")?.title)

            // Switch active owner to uid_account_b offline -> sees only Account B data, no Guest pins or sessions
            vm.clearHistorySearch()
            vm.repository.switchActiveOwner("uid_account_b", defaultDisplayName = "User B")
            awaitCondition {
                val ids = vm.historyUiState.value.groups.flatMap { it.entries }.map { it.session.sessionId }
                "s_owner_b" in ids && "s_guest_secret" !in ids
            }
            assertFalse(vm.historyUiState.value.groups.any { it.isPinnedGroup })

            // Offline search by message text works seamlessly in Room for uid_account_b
            vm.updateHistorySearch("telescope")
            awaitCondition {
                val ids = vm.historyUiState.value.groups.flatMap { it.entries }.map { it.session.sessionId }
                !vm.historyUiState.value.isSearching && ids == listOf("s_owner_b")
            }

            // Rapid search clear cancels searching indicator cleanly
            vm.updateHistorySearch("temporary_query")
            vm.clearHistorySearch()
            awaitCondition { vm.historyUiState.value.query.isEmpty() && !vm.historyUiState.value.isSearching }
            assertNotNull(repository.getSessionByIdSync("s_owner_b"))
        } finally {
            collectorJob.cancel()
        }
    }
}
