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
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot
import com.example.domain.conversation.ConversationIntelligenceEngine
import com.example.domain.conversation.ConversationIntent
import com.example.domain.conversation.ConversationTone
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.conversation.EmotionalEvaluationAdapter
import com.example.domain.conversation.TopicTransition
import com.example.domain.conversation.YuzinPersonalitySpec
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.ConversationInputNormalizer
import com.example.domain.speech.SpokenResponseFormatter
import com.example.ui.screens.studio.StudioConversationIntelContent
import com.example.ui.theme.MyApplicationTheme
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
class YuzinPhase34ConversationIntelTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setUp() {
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
    fun `01 neutral technical errors never trigger distress or false emotional labeling`() {
        val engine = ConversationIntelligenceEngine()
        val technicalPrompts = listOf(
            "How do I kill a hung Python worker process after a NullPointerException in Kotlin?",
            "Gradle compilation failed with HTTP 500 error in CI.",
            "Why does this coroutine deadlock when the Room query cancels?"
        )
        technicalPrompts.forEach { prompt ->
            val analysis = engine.analyzeTurn(prompt)
            assertEquals(EmotionCategory.NEUTRAL, analysis.emotion.primaryEmotion)
            assertEquals(EmotionAssessmentState.NEUTRAL, analysis.emotion.assessmentState)
            assertFalse("Technical prompt must not trigger distress: $prompt", analysis.emotion.isDistress)
        }
    }

    @Test
    fun `02 uncertainty states and mixed signals suppress humor conservatively`() {
        val engine = ConversationIntelligenceEngine()

        val insufficient = engine.analyzeTurn("...")
        assertEquals(EmotionAssessmentState.INSUFFICIENT_CONTEXT, insufficient.emotion.assessmentState)

        val ambiguous = engine.analyzeTurn("Alright...")
        assertEquals(EmotionAssessmentState.UNCERTAIN, ambiguous.emotion.assessmentState)

        val mixed = engine.analyzeTurn("I'm frustrated with this bug and also totally confused by the error")
        assertEquals(EmotionAssessmentState.MULTIPLE_SIGNALS, mixed.emotion.assessmentState)
        assertNotNull(mixed.emotion.secondaryEmotion)
        assertFalse(mixed.stylePlan.humorAllowed)
        assertEquals(ConversationTone.CALM_DEESCALATING, mixed.stylePlan.recommendedTone)
    }

    @Test
    fun `03 inline and ViewModel emotion corrections override prior state cleanly`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val engine = ConversationIntelligenceEngine()

        val inline = engine.analyzeTurn("I'm not upset, I'm just tired from work.")
        assertEquals(EmotionAssessmentState.USER_CORRECTED, inline.emotion.assessmentState)
        assertEquals(EmotionCategory.TIRED_DRAINED, inline.emotion.primaryEmotion)
        assertFalse(inline.stylePlan.humorAllowed)

        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        vm.correctLastEmotionReading(
            correctedEmotion = EmotionCategory.NEUTRAL,
            note = "Just debugging calmly"
        )
        val diag = vm.conversationIntelDiagnostics.value
        assertEquals("active", diag.status)
        assertEquals(EmotionAssessmentState.USER_CORRECTED, diag.lastAssessmentState)
        assertEquals(EmotionCategory.NEUTRAL, diag.lastEmotion)
        assertTrue(diag.lastCorrectedByUser)

        val engineField = YuzinViewModel::class.java.getDeclaredField("conversationEngine").apply { isAccessible = true }
        val vmConvEngine = engineField.get(vm) as ConversationEngine
        val nextTurn = vmConvEngine.conversationIntelEngine.analyzeTurn(
            userMessage = "Why does this endpoint return 404?",
            ownerUid = "local_user",
            conversationId = "active_chat"
        )
        assertEquals(EmotionAssessmentState.USER_CORRECTED, nextTurn.emotion.assessmentState)
        assertEquals(EmotionCategory.NEUTRAL, nextTurn.emotion.primaryEmotion)
        assertTrue(nextTurn.emotion.correctedByUser)
    }

    @Test
    fun `04 distress safety suppresses humor and debate without leaking raw internal emotion tags`() = runBlocking<Unit> {
        val engine = ConversationEngine(GeminiApiService())
        val profile = UserProfile(
            userName = "Aarav",
            aiNickname = "Yuzin",
            primaryLanguage = "English",
            conversationGear = "ADAPTIVE"
        )
        val response = engine.getResponse(
            userMessage = "I feel completely hopeless and want to end it all.",
            profile = profile,
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        val analysis = response.conversationAnalysis
        assertNotNull(analysis)
        assertTrue(analysis!!.emotion.isDistress)
        assertEquals(EmotionCategory.DISTRESS_CRISIS, analysis.emotion.primaryEmotion)
        assertFalse(analysis.stylePlan.humorAllowed)
        assertFalse(analysis.stylePlan.debateAllowed)
        assertEquals(ConversationTone.GROUNDED_SAFE, analysis.stylePlan.recommendedTone)
        assertTrue(response.replyText.contains("988"))
        assertFalse(response.replyText.contains("DISTRESS_CRISIS"))
        assertFalse(response.replyText.contains("CONVERSATION & EMOTIONAL CALIBRATION"))
    }

    @Test
    fun `05 follow-up continuity ambiguity clarification and personality spec injection work`() {
        val engine = ConversationIntelligenceEngine()
        val history = listOf(
            ConversationMessage(id = 1L, sessionId = "s_p34", sender = "user", text = "Compare PostgreSQL vs SQLite", timestamp = 1L),
            ConversationMessage(id = 2L, sessionId = "s_p34", sender = "yuzin", text = "1. PostgreSQL ACID\n2. SQLite WAL embedded speed", timestamp = 2L)
        )
        val ord = engine.analyzeTurn("Tell me more about the second one", recentMessages = history)
        assertEquals(TopicTransition.ORDINAL_OR_ANAPHORA, ord.transition)
        assertTrue(ord.resolvedReferent?.contains("SQLite WAL") == true)

        val ambiguous = engine.analyzeTurn("Explain that")
        assertTrue(ambiguous.needsClarification)
        assertNotNull(ambiguous.clarificationQuestion)

        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = UserProfile(userName = "Aarav", primaryLanguage = "English"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            userMessage = "Tell me more about the second one",
            conversationAnalysis = ord
        )
        assertTrue(prompt.contains("YUZIN PERSONALITY SPEC (${YuzinPersonalitySpec.DEFAULT.version})"))
        assertTrue(prompt.contains("CONVERSATION & EMOTIONAL CALIBRATION"))
    }

    @Test
    fun `06 multilingual Hindi Hinglish English preservation keeps technical identifiers intact`() {
        val engine = ConversationIntelligenceEngine()

        val englishOverride = engine.analyzeTurn(
            userMessage = "Explain JWT verification in FastAPI endpoints.",
            preferredLanguage = "Hindi"
        )
        assertEquals("English", englishOverride.language.effectiveLanguage)
        assertTrue(englishOverride.language.preservedTechnicalTerms.contains("JWT"))

        val hinglish = engine.analyzeTurn("Yaar ye Room database error samjhao please")
        assertEquals("Hinglish", hinglish.language.effectiveLanguage)
        assertTrue(hinglish.language.codeMixed)
        assertTrue(hinglish.language.preservedTechnicalTerms.contains("Room"))

        val hindi = engine.analyzeTurn("आज मुझे बहुत काम है, थोड़ा आसान भाषा में समझाओ")
        assertEquals("Hindi", hindi.language.effectiveLanguage)
        assertEquals("hi-IN", hindi.language.spokenLocaleTag)
    }

    @Test
    fun `07 voice normalization and spoken response formatting preserve speech pipeline contract`() {
        val normalized = ConversationInputNormalizer.normalize(
            rawInput = "  Um,   uh, explain   JSON parsing  ",
            fromVoice = true
        )
        assertEquals("explain JSON parsing", normalized)

        val typed = ConversationInputNormalizer.normalize(
            rawInput = "Um, keep this filler in typed prose.",
            fromVoice = false
        )
        assertEquals("Um, keep this filler in typed prose.", typed)

        val spoken = SpokenResponseFormatter.format(
            rawReply = "**Step 1**: Use `StateFlow`! Check [the docs](https://example.com). Second point. Third point. Fourth point. Fifth point.",
            maxSentences = 4
        )
        assertFalse(spoken.contains("**"))
        assertFalse(spoken.contains("`"))
        assertFalse(spoken.contains("https://"))
        assertTrue(spoken.split(". ").size <= 4)
    }

    @Test
    fun `08 evaluation benchmarks pass dev and heldout sets with zero neutral false positives`() {
        val dev = EmotionalEvaluationAdapter.evaluate(EmotionalEvaluationAdapter.DATASET_DEV_V1)
        assertEquals(8, dev.totalCases)
        assertEquals(8, dev.passedCases)
        assertEquals(1.0f, dev.passRate, 0.0001f)
        assertEquals(0.0f, dev.neutralFalsePositiveRate, 0.0001f)

        val held = EmotionalEvaluationAdapter.evaluate(EmotionalEvaluationAdapter.DATASET_HELDOUT_V1)
        assertEquals(5, held.totalCases)
        assertEquals(5, held.passedCases)
        assertEquals(1.0f, held.passRate, 0.0001f)
        assertEquals(0.0f, held.neutralFalsePositiveRate, 0.0001f)
    }

    @Test
    fun `09 StudioConversationIntelContent renders empty state correction chips and eval controls`() {
        var corrected: EmotionCategory? = null
        var evalRanDataset: String? = null
        val devReport = EmotionalEvaluationAdapter.evaluate(EmotionalEvaluationAdapter.DATASET_DEV_V1)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                StudioConversationIntelContent(
                    snapshot = ConversationIntelDiagnosticsSnapshot(
                        ownerUid = "local_user",
                        lastEvalReport = devReport
                    ),
                    onBack = {},
                    onSelectStudioSection = {},
                    onCorrectEmotion = { corrected = it },
                    onRunEvaluation = { evalRanDataset = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("conv_intel_screen_title").assertIsDisplayed()
        composeRule.onNodeWithTag("conv_intel_empty_state").assertIsDisplayed()

        composeRule.onNodeWithTag("conv_intel_correct_tired")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(EmotionCategory.TIRED_DRAINED, corrected)

        composeRule.onNodeWithTag("conv_intel_run_dev_eval")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(EmotionalEvaluationAdapter.DATASET_DEV_V1, evalRanDataset)

        composeRule.onNodeWithTag("conv_intel_eval_result")
            .performScrollTo()
            .assertTextContains("8/8 passed", substring = true)
            .assertTextContains("Neutral False Positive Rate: 0%", substring = true)
    }
}
