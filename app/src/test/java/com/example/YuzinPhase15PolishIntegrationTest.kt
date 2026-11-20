package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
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
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.speech.TtsEngineMode
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase15PolishIntegrationTest {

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
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.cloudSyncEngine.shutdown()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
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

    private fun createVm(): YuzinViewModel = YuzinViewModel(app).also { createdViewModels.add(it) }

    @Test
    fun `personality prompt builder includes configured tone pacing code switching and dark humor`() {
        val profile = UserProfile(
            userName = "Atharva",
            aiNickname = "Yuzin",
            conversationTone = "Gentle & Supportive",
            adaptivePacing = "In-Depth",
            codeSwitchingStyle = "Casual Slang",
            darkHumor = 0.65f,
            sarcasm = 0.45f
        )

        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = profile,
            personality = profile.toPersonalityProfile(),
            memories = emptyList(),
            userMessage = "What should I focus on today?"
        )

        assertTrue(prompt.contains("Tone: Gentle & Supportive"))
        assertTrue(prompt.contains("Adaptive Pacing: In-Depth"))
        assertTrue(prompt.contains("Code-Switching Style: Casual Slang"))
        assertTrue(prompt.contains("Dark Humor: 0.65"))

        val distressPrompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = profile,
            personality = profile.toPersonalityProfile(),
            memories = emptyList(),
            isDistress = true,
            userMessage = "I feel overwhelmed and hopeless tonight"
        )
        assertTrue(distressPrompt.contains("Dark Humor: 0.0"))
        assertTrue(distressPrompt.contains("Sarcasm: 0.0"))
    }

    @Test
    fun `stopAiGeneration cancels active request and retryLastPrompt avoids duplicate user message`() = runBlocking<Unit> {
        val vm = createVm()
        vm.startNewChat()
        repeat(20) {
            if (vm.currentSessionId.value.isNotBlank()) return@repeat
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(50)
        }
        val sessionId = vm.currentSessionId.value
        assertTrue(sessionId.isNotBlank())

        // Seed an unanswered user message matching lastRetryablePrompt behavior
        repository.insertMessage(sessionId = sessionId, sender = "user", text = "Explain black holes")
        repeat(30) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.messages.value.lastOrNull()?.text == "Explain black holes") return@repeat
            delay(50)
        }
        assertEquals("Explain black holes", vm.messages.value.lastOrNull()?.text)

        // Simulate active generation state via internal field for deterministic cancellation check
        val isThinkingField = YuzinViewModel::class.java.getDeclaredField("_isThinking")
        isThinkingField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val thinkingFlow = isThinkingField.get(vm) as MutableStateFlow<Boolean>
        thinkingFlow.value = true

        assertTrue(vm.isThinking.value)
        vm.stopAiGeneration()
        assertFalse(vm.isThinking.value)

        // Calling retryLastPrompt when the last transcript item is already that unanswered user message
        // should NOT duplicate the user bubble
        vm.retryLastPrompt("Explain black holes")
        delay(450)

        val userOccurrences = repository.getMessagesRawSync(repository.activeOwnerId)
            .count { it.sessionId == sessionId && it.sender == "user" && it.text == "Explain black holes" }
        assertEquals(1, userOccurrences)
    }

    @Test
    fun `onboarding step 7 disagreement choice persists to UserProfile and back button steps back`() = runBlocking<Unit> {
        val vm = createVm()
        delay(150)

        var finishedCalled = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                OnboardingScreen(
                    viewModel = vm,
                    onFinished = { finishedCalled = true }
                )
            }
        }

        // Advance from step 1 to step 7
        repeat(6) {
            composeRule.onNodeWithText("Next").performClick()
        }

        // Step Back works
        composeRule.onNodeWithTag("onboarding_back_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Next").performClick()

        // Choose supportive preference on Step 7
        composeRule.onNodeWithText("Mostly listen and support, debate only when I ask").performScrollTo().performClick()

        // Advance through Step 8 & Step 9 and finish
        composeRule.onNodeWithText("Next").performClick()
        composeRule.onNodeWithText("Next").performClick()
        composeRule.onNodeWithText("Meet Yuzin").performClick()
        composeRule.waitForIdle()
        delay(200)

        assertTrue(finishedCalled)
        val saved = repository.getUserProfileSync()
        assertTrue(saved.isOnboardingCompleted)
        assertEquals(0.2f, saved.debate, 0.01f)
        assertEquals("Gentle & Supportive", saved.conversationTone)
    }

    @Test
    fun `theme mode switches LocalYuzinColors cleanly on MemoriesScreen and HistoryScreen`() = runBlocking<Unit> {
        val vm = createVm()
        delay(150)
        repository.addMemory(MemoryItem(category = "Preference", content = "Prefers dark espresso"))

        val themeState = mutableStateOf("LIGHT")
        val showHistory = mutableStateOf(false)
        var observedIsDark: Boolean? = null

        composeRule.setContent {
            MyApplicationTheme(themeMode = themeState.value) {
                observedIsDark = LocalYuzinColors.current.isDark
                if (!showHistory.value) {
                    MemoriesScreen(viewModel = vm, onBack = {})
                } else {
                    HistoryScreen(viewModel = vm, onBack = {}, onSessionSelected = {})
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(false, observedIsDark)
        composeRule.onNodeWithText("What Yuzin Remembers").assertIsDisplayed()

        themeState.value = "DARK"
        composeRule.waitForIdle()
        assertEquals(true, observedIsDark)

        // Verify HistoryScreen also composes cleanly in Light Mode
        themeState.value = "LIGHT"
        showHistory.value = true
        composeRule.waitForIdle()
        assertEquals(false, observedIsDark)
        composeRule.onNodeWithText("Conversation History").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp")
    fun `chat screen displays stop generation control, retry button on local fallback, and 48dp header icons`() = runBlocking<Unit> {
        val vm = createVm()
        vm.startNewChat()
        repeat(20) {
            if (vm.currentSessionId.value.isNotBlank()) return@repeat
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(50)
        }
        val sessionId = vm.currentSessionId.value

        repository.insertMessage(sessionId = sessionId, sender = "user", text = "Explain mRNA briefly")
        repository.insertMessage(
            sessionId = sessionId,
            sender = "yuzin",
            text = "Offline fallback answer.",
            isLiveGemini = false
        )
        repeat(30) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.messages.value.any { it.sender == "yuzin" && it.text == "Offline fallback answer." }) return@repeat
            delay(50)
        }
        assertTrue(vm.messages.value.any { it.sender == "yuzin" && it.text == "Offline fallback answer." })

        val isThinkingField = YuzinViewModel::class.java.getDeclaredField("_isThinking")
        isThinkingField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val thinkingFlow = isThinkingField.get(vm) as MutableStateFlow<Boolean>

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                ChatScreen(
                    viewModel = vm,
                    onNavigateToMemories = {},
                    onNavigateToPersonality = {},
                    onNavigateToVoice = {},
                    onNavigateToHistory = {},
                    onNavigateToPrivacy = {}
                )
            }
        }

        composeRule.waitForIdle()

        // Verify key header pills & >=48dp accessible hit targets on right-side actions
        composeRule.onNodeWithTag("wake_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_mode_toggle_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_sync_status_pill").assertIsDisplayed()
        listOf("theme_toggle_btn", "new_chat_button", "history_button", "settings_button").forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            val minPx = with(composeRule.density) { 48.dp.toPx() } - 0.5f
            assertTrue("Expected $tag touch width >= 48dp, was ${node.touchBoundsInRoot.width}", node.touchBoundsInRoot.width >= minPx)
            assertTrue("Expected $tag touch height >= 48dp, was ${node.touchBoundsInRoot.height}", node.touchBoundsInRoot.height >= minPx)
        }
        composeRule.onNodeWithTag("voice_mic_button").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("chat_send_button").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

        // Retry affordance visible when latest assistant reply fell back to Local Knowledge
        composeRule.onNodeWithTag("chat_transcript_list").performScrollToNode(hasTestTag("retry_message_btn"))
        composeRule.onNodeWithTag("retry_message_btn").assertIsDisplayed()

        // Thinking bubble & Stop Generation banner appear when isThinking == true and cancel cleanly on click
        thinkingFlow.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_generation_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(vm.isThinking.value)
    }

    @Test
    fun `personality and voice screens persist newly exposed settings`() = runBlocking<Unit> {
        val vm = createVm()
        delay(150)

        val showVoice = mutableStateOf(false)
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                if (!showVoice.value) {
                    PersonalityScreen(viewModel = vm, onBack = {})
                } else {
                    VoiceLanguageScreen(viewModel = vm, onBack = {})
                }
            }
        }

        composeRule.onNodeWithTag("tone_chip_gentle_and_supportive").performScrollTo().performClick()
        composeRule.onNodeWithTag("pacing_chip_concise").performScrollTo().performClick()
        composeRule.onNodeWithTag("research_mode_ALWAYS").performScrollTo().performClick()
        composeRule.waitForIdle()
        delay(200)

        var profile = repository.getUserProfileSync()
        assertEquals("Gentle & Supportive", profile.conversationTone)
        assertEquals("Concise", profile.adaptivePacing)
        assertEquals("ALWAYS", profile.researchMode)

        showVoice.value = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lang_chip_spanish").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tts_engine_mode_neural_cloud").performScrollTo().performClick()
        composeRule.waitForIdle()
        vm.setSpeakingSpeed(1.25f)
        repeat(30) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            val current = repository.getUserProfileSync()
            if (current.primaryLanguage == "Spanish" &&
                current.ttsEngineMode == TtsEngineMode.NEURAL_CLOUD.name &&
                kotlin.math.abs(current.speakingSpeed - 1.25f) < 0.01f
            ) {
                return@repeat
            }
            delay(50)
        }

        profile = repository.getUserProfileSync()
        assertEquals("Spanish", profile.primaryLanguage)
        assertEquals(TtsEngineMode.NEURAL_CLOUD.name, profile.ttsEngineMode)
        assertEquals(1.25f, profile.speakingSpeed, 0.01f)
    }
}
