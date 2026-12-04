package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiResponse
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.proactive.ProactiveManager
import com.example.domain.research.ResearchSource
import com.example.domain.research.SourceAuthorityTier
import com.example.domain.training.behaviour.ConversationFeedbackRecord
import com.example.domain.training.behaviour.FeedbackIssueType
import com.example.domain.training.behaviour.FeedbackRating
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.chat.ChatBannerKind
import com.example.ui.screens.chat.MarkdownBlock
import com.example.ui.screens.chat.MarkdownMessageRenderer
import com.example.ui.screens.chat.buildChatMessageUiItems
import com.example.ui.screens.chat.parseInlineMarkdownAnnotatedString
import com.example.ui.screens.chat.parseMarkdownBlocks
import com.example.ui.screens.chat.resolveActiveChatBanner
import com.example.ui.screens.chat.resolveChatAiStatusUi
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
class YuzinPhase28_4ChatRedesignTest {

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
            repository.saveUserProfile(
                UserProfile(
                    ownerId = "local_user",
                    userName = "Atharva",
                    aiNickname = "Yuzin",
                    isOnboardingCompleted = true,
                    themeMode = "DARK"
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
        return YuzinViewModel(app).also { createdViewModels.add(it) }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 4000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25L, TimeUnit.MILLISECONDS)
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun installInstantGemini(vm: YuzinViewModel, replyText: String = "Here is a structured reply.") {
        val fakeService = object : GeminiApiService(app) {
            override suspend fun generateContentWithProfile(
                context: Context?,
                systemInstruction: String,
                conversationHistory: List<Pair<String, String>>,
                userMessage: String,
                profile: ModelGenerationProfile
            ): GeminiDiagnosticResult {
                val diag = AiDiagnostic(
                    code = AiDiagnosticCode.LIVE_SUCCESS,
                    summary = "Online reply",
                    isLiveGemini = true
                )
                return GeminiDiagnosticResult(
                    isSuccess = true,
                    text = replyText,
                    diagnostic = diag
                )
            }
        }
        val engineField = YuzinViewModel::class.java.getDeclaredField("conversationEngine").apply { isAccessible = true }
        engineField.set(vm, ConversationEngine(fakeService, app))
    }

    @Test
    fun `01 markdown parser handles headings bold italic lists inline code fenced blocks tables and quotes`() {
        val sample = """
            # Main Title
            ## Subsection
            Intro with **bold**, *italic*, ~~old~~, and `val x = 42`.

            - Bullet item one
            1. Ordered step one

            > A calm quote block

            ```kotlin
            fun greet() = println("Hello Yuzin")
            ```

            | Key | Value |
            | --- | --- |
            | Mode | Calm |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(sample)
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.level == 1 && it.text == "Main Title" })
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.level == 2 && it.text == "Subsection" })
        assertTrue(blocks.any { it is MarkdownBlock.Paragraph })
        assertTrue(blocks.any { it is MarkdownBlock.BulletItem && it.text == "Bullet item one" })
        assertTrue(blocks.any { it is MarkdownBlock.NumberedItem && it.number == "1" })
        assertTrue(blocks.any { it is MarkdownBlock.BlockQuote && it.text == "A calm quote block" })
        val codeBlock = blocks.filterIsInstance<MarkdownBlock.CodeBlock>().first()
        assertEquals("kotlin", codeBlock.language)
        assertTrue(codeBlock.code.contains("fun greet()"))
        assertFalse(codeBlock.isIncomplete)
        val table = blocks.filterIsInstance<MarkdownBlock.Table>().first()
        assertEquals(listOf("Key", "Value"), table.headers)
        assertEquals(listOf("Mode", "Calm"), table.rows.first())
    }

    @Test
    fun `02 markdown parser safely handles partial streaming fences unclosed spans and malformed input`() {
        val partialStreaming = """
            Streaming explanation with `unclosed_inline
            ```python
            def stream():
                return "still typing"
        """.trimIndent()

        val blocks = parseMarkdownBlocks(partialStreaming)
        val code = blocks.filterIsInstance<MarkdownBlock.CodeBlock>().firstOrNull()
        assertNotNull(code)
        assertTrue(code!!.isIncomplete)
        assertEquals("python", code.language)
        assertTrue(code.code.contains("def stream()"))

        val annotated = parseInlineMarkdownAnnotatedString(
            raw = "Partial **unclosed bold and [unsafe](javascript:alert(1)) plus [safe](https://example.com)",
            linkColor = Color.Blue,
            inlineCodeBackground = Color.LightGray,
            inlineCodeForeground = Color.Black
        )
        val annotations = annotated.getStringAnnotations("URL", 0, annotated.length)
        assertEquals(1, annotations.size)
        assertEquals("https://example.com", annotations.first().item)
    }

    @Test
    fun `03 markdown renderer copies fenced code block and renders code block UI`() {
        val markdown = """
            ### Code Example
            ```kotlin
            val answer = 42
            ```
        """.trimIndent()

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                MarkdownMessageRenderer(text = markdown)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("markdown_code_block_1").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_code_block_btn_1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copiedText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("val answer = 42", copiedText)
    }

    @Test
    fun `04 empty conversation state shows friendly welcome and starter prompt triggers send`() = runBlocking<Unit> {
        val vm = newViewModel()
        installInstantGemini(vm, "Agenda looks calm today.")
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("empty_conversation_state").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome back, Atharva").assertIsDisplayed()
        composeRule.onNodeWithTag("empty_prompt_chip_0").assertIsDisplayed().performClick()

        awaitCondition { vm.messages.value.any { it.sender == "user" } }
        composeRule.waitForIdle()
        assertTrue(vm.messages.value.any { it.sender == "user" && it.text.contains("agenda") })
    }

    @Test
    fun `05 minimal header omits permanent gear bar and hides internal model names`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val latestDiagField = YuzinViewModel::class.java.getDeclaredField("_latestDiagnostic").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (latestDiagField.get(vm) as MutableStateFlow<AiDiagnostic?>).value = AiDiagnostic(
            code = AiDiagnosticCode.APP_CHECK_FAILURE,
            summary = "Offline fallback active",
            isLiveGemini = false,
            modelAttempted = "gemini-2.5-flash"
        )

        val aiUi = resolveChatAiStatusUi(
            isThinking = false,
            isNetworkOnline = true,
            latestDiagnostic = AiDiagnostic(
                code = AiDiagnosticCode.APP_CHECK_FAILURE,
                summary = "Offline fallback active",
                isLiveGemini = false,
                modelAttempted = "gemini-2.5-flash"
            )
        )
        assertEquals("Local", aiUi.label)
        assertFalse(aiUi.label.contains("APP_CHECK"))
        assertFalse(aiUi.label.contains("gemini"))

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("app_title_text").assertIsDisplayed()
        composeRule.onNodeWithTag("history_button").assertIsDisplayed()
        composeRule.onNodeWithTag("new_chat_button").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_ai_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_mode_toggle_pill").assertIsDisplayed()
        composeRule.onAllNodesWithTag("gear_pill_ADAPTIVE").assertCountEquals(0)
        composeRule.onAllNodesWithText("gemini-2.5-flash", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("App Check", substring = true).assertCountEquals(0)
    }

    @Test
    fun `06 ChatScreen renders cleanly across light dark compact medium and expanded widths`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val sid = vm.currentSessionId.value
        db.conversationDao().insertMessage(
            ConversationMessage(sessionId = sid, ownerId = "local_user", sender = "user", text = "Show compact to tablet layout")
        )
        db.conversationDao().insertMessage(
            ConversationMessage(sessionId = sid, ownerId = "local_user", sender = "yuzin", text = "**Adaptive** layout ready.", isLiveGemini = true)
        )
        awaitCondition { vm.messages.value.size >= 2 }

        val widthState = mutableStateOf(380.dp)
        val themeState = mutableStateOf("LIGHT")

        composeRule.setContent {
            MyApplicationTheme(themeMode = themeState.value, reducedMotionOverride = true) {
                Box(modifier = androidx.compose.ui.Modifier.width(widthState.value)) {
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
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
        composeRule.onNodeWithText("Show compact to tablet layout").assertIsDisplayed()

        // Medium Light -> Dark
        composeRule.runOnUiThread {
            widthState.value = 700.dp
            themeState.value = "DARK"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
        composeRule.onNodeWithText("Show compact to tablet layout").assertIsDisplayed()

        // Expanded Dark
        composeRule.runOnUiThread { widthState.value = 960.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_transcript_list").assertIsDisplayed()
        composeRule.onNodeWithTag("floating_chat_composer").assertIsDisplayed()
    }

    @Test
    fun `07 priority banner slot shows highest priority notice and never stacks redundant banners`() = runBlocking<Unit> {
        val prioritized = resolveActiveChatBanner(
            errorMessage = "Voice error occurred",
            syncConflicts = emptyList(),
            accountStatusMessage = "Sync update",
            statusNotice = "TTS notice"
        )
        assertNotNull(prioritized)
        assertEquals(ChatBannerKind.ERROR, prioritized!!.kind)
        assertEquals(2, prioritized.queuedNoticeCount)

        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val errField = YuzinViewModel::class.java.getDeclaredField("_errorMessage").apply { isAccessible = true }
        val accField = YuzinViewModel::class.java.getDeclaredField("_accountStatusMessage").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (errField.get(vm) as MutableStateFlow<String?>).value = "Microphone timeout"
        @Suppress("UNCHECKED_CAST")
        (accField.get(vm) as MutableStateFlow<String?>).value = "Account notice queued"

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("chat_priority_banner").assertIsDisplayed()
        composeRule.onAllNodesWithTag("chat_account_status_banner").assertCountEquals(0)
    }

    @Test
    fun `08 composer guards empty sends supports multiline input and clears after send`() = runBlocking<Unit> {
        val vm = newViewModel()
        installInstantGemini(vm, "Multiline handled cleanly.")
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("chat_send_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("chat_text_input").performTextInput("Line 1\nLine 2")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_send_button").assertIsEnabled().performClick()

        awaitCondition { vm.messages.value.any { it.sender == "user" && it.text.contains("Line 2") } }
        composeRule.waitForIdle()
        assertEquals("", vm.composerText.value)
        composeRule.onNodeWithTag("chat_send_button").assertIsNotEnabled()
    }

    @Test
    fun `09 QuickToolsSheet switches conversation gear applies prompt and excludes developer diagnostics`() = runBlocking<Unit> {
        val vm = newViewModel()
        installInstantGemini(vm)
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("quick_tools_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_quick_tools_sheet").assertIsDisplayed()
        composeRule.onAllNodesWithText("Training Lab", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Diagnostics", substring = true).assertCountEquals(0)
        composeRule.onNodeWithTag("gear_pill_DEBATE").assertIsDisplayed().performClick()

        awaitCondition { vm.userProfile.value.conversationGear == "DEBATE" }
        assertEquals("DEBATE", vm.userProfile.value.conversationGear)
    }

    @Test
    fun `10 assistant bubble renders grounded sources citations memory pill copy and replay actions`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val sid = vm.currentSessionId.value
        val sourcesJson = ResearchSource.toJsonArray(
            listOf(
                ResearchSource(
                    title = "Android Developers Guide",
                    url = "https://developer.android.com/compose",
                    domain = "developer.android.com",
                    authorityTier = SourceAuthorityTier.REFERENCE_ENCYCLOPEDIA
                ),
                ResearchSource(
                    title = "Blocked Link",
                    url = "javascript:alert(1)",
                    domain = "bad.local",
                    authorityTier = SourceAuthorityTier.LOW_CONFIDENCE
                )
            )
        )
        val diagJson = AiDiagnostic(
            code = AiDiagnosticCode.LIVE_SUCCESS,
            summary = "Online verified reply",
            isLiveGemini = true,
            knowledgeCitations = listOf("Android Design Tokens Guide §2.1"),
            knowledgeGapSummary = "Verified against bundled docs"
        ).toJson()

        db.conversationDao().insertMessage(
            ConversationMessage(
                sessionId = sid,
                ownerId = "local_user",
                sender = "yuzin",
                text = "Here is **Compose** guidance.",
                memoryExtracted = "Prefers Compose",
                isResearched = true,
                researchStatus = "VERIFIED",
                researchSourcesJson = sourcesJson,
                isLiveGemini = true,
                aiDiagnosticJson = diagJson
            )
        )
        awaitCondition { vm.messages.value.any { it.sender == "yuzin" } }
        val msgId = vm.messages.value.first { it.sender == "yuzin" }.id

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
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

        composeRule.onNodeWithText("Web grounded").assertIsDisplayed()
        composeRule.onNodeWithText("Saved: Prefers Compose").assertIsDisplayed()
        composeRule.onNodeWithText("Android Developers Guide").assertIsDisplayed()
        composeRule.onAllNodesWithText("Blocked Link").assertCountEquals(0)
        composeRule.onNodeWithTag("chat_knowledge_citations_card").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_message_$msgId").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("Here is **Compose** guidance.", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        composeRule.onNodeWithTag("replay_speech_$msgId").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_pos_$msgId").assertIsDisplayed().performClick()
        awaitCondition { vm.behaviourTrainingState.value.feedbackList.any { it.messageId == msgId } }
    }

    @Test
    fun `11 streaming indicator renders live Markdown in isolation and stops cleanly`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        val thinkingField = YuzinViewModel::class.java.getDeclaredField("_isThinking").apply { isAccessible = true }
        val streamField = YuzinViewModel::class.java.getDeclaredField("_streamingAssistantText").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val thinkingFlow = thinkingField.get(vm) as MutableStateFlow<Boolean>
        @Suppress("UNCHECKED_CAST")
        val streamFlow = streamField.get(vm) as MutableStateFlow<String?>

        thinkingFlow.value = true
        streamFlow.value = "First chunk"

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("chat_transcript_list").performScrollToNode(hasTestTag("thinking_bubble"))
        composeRule.onNodeWithTag("streaming_assistant_text").assertTextContains("First chunk", substring = true)

        streamFlow.value = "First chunk and **updated token**"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_assistant_text").assertTextContains("updated token", substring = true)

        composeRule.onNodeWithTag("stop_generation_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(vm.isThinking.value)
    }

    @Test
    fun `12 feedback dialog handles constrained height safely without layout loop`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val sid = vm.currentSessionId.value
        db.conversationDao().insertMessage(
            ConversationMessage(sessionId = sid, ownerId = "local_user", sender = "user", text = "Test prompt")
        )
        db.conversationDao().insertMessage(
            ConversationMessage(sessionId = sid, ownerId = "local_user", sender = "yuzin", text = "Initial answer", isLiveGemini = true)
        )
        awaitCondition { vm.messages.value.any { it.sender == "yuzin" } }
        val msgId = vm.messages.value.first { it.sender == "yuzin" }.id

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("feedback_neg_$msgId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feedback_reason_POOR_TONE").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_correction_input").performTextInput("Warmer phrasing")
        composeRule.onNodeWithTag("feedback_submit_btn").performClick()

        awaitCondition { vm.behaviourTrainingState.value.feedbackList.any { it.messageId == msgId } }
        val saved = vm.behaviourTrainingState.value.feedbackList.first { it.messageId == msgId }
        assertEquals(FeedbackRating.NEGATIVE, saved.rating)
        assertTrue(FeedbackIssueType.POOR_TONE in saved.reasons)
    }

    @Test
    fun `13 buildChatMessageUiItems pre-indexes feedback and safe sources in single pass`() {
        val userMsg = ConversationMessage(id = 10L, sessionId = "s1", sender = "user", text = "Explain SQLite")
        val yuzinMsg = ConversationMessage(
            id = 11L,
            sessionId = "s1",
            sender = "yuzin",
            text = "SQLite is embedded.",
            isLiveGemini = true,
            aiDiagnosticJson = AiDiagnostic(
                code = AiDiagnosticCode.LIVE_SUCCESS,
                summary = "Online reply",
                isLiveGemini = true,
                knowledgeCitations = listOf("Doc A")
            ).toJson(),
            researchSourcesJson = ResearchSource.toJsonArray(
                listOf(
                    ResearchSource("Valid", "https://sqlite.org", domain = "sqlite.org"),
                    ResearchSource("Unsafe", "file:///etc/passwd", domain = "local")
                )
            )
        )
        val feedback = listOf(
            ConversationFeedbackRecord(
                feedbackId = "fb_1",
                ownerId = "local_user",
                sessionId = "s1",
                messageId = 11L,
                messageTimestamp = 1700000000000L,
                userPromptRedacted = "Explain SQLite",
                assistantReplyRedacted = "SQLite is embedded.",
                rating = FeedbackRating.POSITIVE
            )
        )

        val result = buildChatMessageUiItems(
            messages = listOf(userMsg, yuzinMsg),
            feedbackList = feedback,
            latestDiagnostic = null,
            isThinking = false
        )
        assertEquals(2, result.size)
        val assistantUi = result[1]
        assertEquals("Explain SQLite", assistantUi.precedingUserPrompt)
        assertEquals(FeedbackRating.POSITIVE, assistantUi.feedbackRating)
        assertEquals(listOf("Doc A"), assistantUi.knowledgeCitations)
        assertEquals(1, assistantUi.safeSources.size)
        assertEquals("https://sqlite.org", assistantUi.safeSources.first().url)
    }

    @Test
    fun `14 voice preview edit dismiss and stop speaking controls work in redesigned composer`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }

        val previewField = YuzinViewModel::class.java.getDeclaredField("_recognizedTranscriptPreview").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (previewField.get(vm) as MutableStateFlow<String>).value = "Voice note draft"

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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

        composeRule.onNodeWithTag("recognized_transcript_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_recognized_preview_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("edit_recognized_transcript_btn").performClick()
        composeRule.waitForIdle()

        assertEquals("Voice note draft", vm.composerText.value)
        composeRule.onNodeWithTag("chat_text_input").assertTextContains("Voice note draft")
    }

    @Test
    fun `15 large font scales 1_5x and 2_0x keep 48dp touch targets and reduced motion renders cleanly`() = runBlocking<Unit> {
        val vm = newViewModel()
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val fontScaleState = mutableStateOf(1.5f)

        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = currentDensity.density, fontScale = fontScaleState.value)
            ) {
                MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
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
        }
        composeRule.waitForIdle()

        listOf(
            "history_button",
            "new_chat_button",
            "theme_toggle_btn",
            "chat_account_signin_btn",
            "settings_button",
            "quick_tools_button",
            "voice_mic_button",
            "voice_output_toggle_btn",
            "chat_send_button"
        ).forEach { tag ->
            val node = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            val minPx = with(composeRule.density) { 48.dp.toPx() } - 0.5f
            assertTrue("Expected $tag width >= 48dp at 1.5x fontScale", node.touchBoundsInRoot.width >= minPx)
            assertTrue("Expected $tag height >= 48dp at 1.5x fontScale", node.touchBoundsInRoot.height >= minPx)
        }

        composeRule.runOnUiThread { fontScaleState.value = 2.0f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_text_input").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_send_button").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
}
