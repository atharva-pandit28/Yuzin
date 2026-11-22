package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchQueryClassifier
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase17IntelligenceTest {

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

    private class FakeDiagnosticGeminiService(
        private val forcedDiagnostic: AiDiagnostic
    ) : GeminiApiService() {
        override suspend fun generateContentWithDiagnostics(
            context: Context?,
            systemInstruction: String,
            conversationHistory: List<Pair<String, String>>,
            userMessage: String,
            enableSearch: Boolean
        ): GeminiDiagnosticResult {
            lastRuntimeDiagnostic = forcedDiagnostic
            return GeminiDiagnosticResult(
                isSuccess = false,
                text = null,
                diagnostic = forcedDiagnostic,
                modelUsed = DEFAULT_MODEL
            )
        }
    }

    @Test
    fun `normalizeConversationContents deduplicates trailing identical user turn and enforces valid role alternation`() {
        val history = listOf(
            "yuzin" to "Dangling initial model greeting",
            "user" to "Hey",
            "user" to "Wait another line",
            "yuzin" to "Hey there!",
            "user" to "Can you tell me about the CJP protest?"
        )

        val normalized = GeminiApiService.normalizeConversationContents(
            conversationHistory = history,
            userMessage = "Can you tell me about the CJP protest?"
        )

        assertEquals(3, normalized.size)
        assertEquals("user" to "Hey\nWait another line", normalized[0])
        assertEquals("model" to "Hey there!", normalized[1])
        assertEquals("user" to "Can you tell me about the CJP protest?", normalized[2])
    }

    @Test
    fun `classifyException identifies CONFIG_OR_AUTH_FAILURE without hiding real causes`() {
        val apiDisabled = Exception("PERMISSION_DENIED: SERVICE_DISABLED firebasevertexai.googleapis.com has not been used in project")
        val diag1 = GeminiApiService.classifyException(primaryEx = apiDisabled, isConfigured = true)
        assertEquals(AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE, diag1.code)
        assertFalse(diag1.isLiveGemini)
        assertTrue(diag1.userFriendlyReason().contains("Firebase AI", ignoreCase = true))

        val unauthenticated = Exception("401 UNAUTHENTICATED: Request had invalid authentication credentials")
        val diag2 = GeminiApiService.classifyException(primaryEx = unauthenticated, isConfigured = true)
        assertEquals(AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE, diag2.code)
        assertEquals(401, diag2.httpStatusCode)
    }

    @Test
    fun `research classifier triggers AUTO search for CJP protest and public events while skipping casual Hinglish`() {
        assertTrue(
            ResearchQueryClassifier.shouldTriggerResearch("Can you tell me about the CJP protest?", ResearchMode.AUTO)
        )
        assertTrue(
            ResearchQueryClassifier.shouldTriggerResearch("What is the latest Supreme Court verdict today?", ResearchMode.AUTO)
        )
        assertFalse(
            ResearchQueryClassifier.shouldTriggerResearch("Nothing, just normally kam kar raha tha.", ResearchMode.AUTO)
        )
        assertFalse(
            ResearchQueryClassifier.shouldTriggerResearch("I'm feeling tired today", ResearchMode.AUTO)
        )
        assertFalse(
            ResearchQueryClassifier.shouldTriggerResearch("What do you think about this?", ResearchMode.AUTO)
        )
    }

    @Test
    fun `casual Hinglish work update gets warm natural reply never offline docs dump`() = runBlocking<Unit> {
        val engine = ConversationEngine(
            FakeDiagnosticGeminiService(AiDiagnostic.appCheckFailure("HTTP 403 App Check token missing"))
        )
        val profile = UserProfile(
            userName = "Atharva",
            aiNickname = "Yuzin",
            primaryLanguage = "English",
            conversationGear = "ADAPTIVE"
        )
        val response = engine.getResponse(
            userMessage = "nothing just normally kam kar raha tha",
            profile = profile,
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )

        assertFalse(response.isLiveGemini)
        val lower = response.replyText.lowercase()
        assertFalse("Should not dump science topic menu: ${response.replyText}", lower.contains("verified offline documentation"))
        assertFalse("Should not contain robotic phrase", lower.contains("all systems operational"))
        assertFalse("Should not contain scripted Hinglish boilerplate", lower.contains("kya explore karein"))
        assertTrue(
            "Expected relaxed acknowledgement in Hinglish: ${response.replyText}",
            lower.contains("kaam") || lower.contains("chal raha") || lower.contains("break") || lower.contains("sahi")
        )
    }

    @Test
    fun `tiredness message gets supportive non-sarcastic response`() = runBlocking<Unit> {
        val engine = ConversationEngine(
            FakeDiagnosticGeminiService(AiDiagnostic.networkFailure("Network offline"))
        )
        val highSarcasmPersonality = PersonalityProfile(
            humor = 0.9f,
            sarcasm = 0.9f,
            darkHumor = 0.7f
        )
        val response = engine.getResponse(
            userMessage = "I'm feeling tired today.",
            profile = UserProfile(userName = "Atharva"),
            personality = highSarcasmPersonality,
            memories = emptyList(),
            recentMessages = emptyList()
        )

        val lower = response.replyText.lowercase()
        assertFalse(lower.contains("verified offline"))
        assertTrue(
            "Expected empathetic supportive acknowledgement: ${response.replyText}",
            lower.contains("rest") || lower.contains("easy") || lower.contains("water") || lower.contains("break")
        )
    }

    @Test
    fun `short follow-up uses immediate recentMessages context and memory retrieval`() = runBlocking<Unit> {
        val memories = listOf(
            MemoryItem(id = 1L, category = "Project", content = "User is building Yuzin Android companion app with Jetpack Compose")
        )
        val recentMessages = listOf(
            ConversationMessage(sessionId = "s1", sender = "user", text = "I'm trying to decide whether to launch Yuzin Android companion app beta this week."),
            ConversationMessage(sessionId = "s1", sender = "yuzin", text = "Launching a focused beta sounds promising if core voice and chat flows feel steady.")
        )

        val retrieved = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = "What do you think about this?",
            allMemories = memories,
            recentMessages = recentMessages
        )
        assertEquals(1, retrieved.size)

        val engine = ConversationEngine(
            FakeDiagnosticGeminiService(AiDiagnostic.networkFailure("Offline"))
        )
        val debateReply = engine.getResponse(
            userMessage = "What do you think about this?",
            profile = UserProfile(userName = "Atharva", conversationGear = "DEBATE"),
            personality = PersonalityProfile(debate = 0.8f),
            memories = memories,
            recentMessages = recentMessages
        )

        val lower = debateReply.replyText.lowercase()
        assertFalse(lower.contains("not sure what you mean"))
        assertTrue(
            "Expected contextual follow-up referencing prior topic: ${debateReply.replyText}",
            lower.contains("beta") || lower.contains("yuzin") || lower.contains("angle")
        )
    }

    @Test
    fun `CJP protest factual fallback explains actual failure category cleanly without fake facts or science menu`() = runBlocking<Unit> {
        val engine = ConversationEngine(
            FakeDiagnosticGeminiService(
                AiDiagnostic.appCheckFailure("HTTP 403 App Check token rejected")
            )
        )
        val response = engine.getResponse(
            userMessage = "Can you tell me about the CJP protest?",
            profile = UserProfile(userName = "Atharva"),
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList(),
            researchMode = ResearchMode.AUTO
        )

        assertFalse(response.isLiveGemini)
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, response.diagnostic.code)
        val lower = response.replyText.lowercase()
        assertFalse("Must not dump unrelated science bullet list: ${response.replyText}", lower.contains("black holes"))
        assertFalse("Must not dump unrelated science bullet list: ${response.replyText}", lower.contains("crispr"))
        assertTrue(
            "Must honestly explain App Check / connectivity reason: ${response.replyText}",
            lower.contains("app check") && lower.contains("cjp protest")
        )
    }

    @Test
    fun `personality modes produce genuinely distinct responses for same query`() = runBlocking<Unit> {
        val engine = ConversationEngine(
            FakeDiagnosticGeminiService(AiDiagnostic.networkFailure("Offline"))
        )
        val prompt = "How should I learn Jetpack Compose faster?"
        val friendReply = engine.getResponse(
            userMessage = prompt,
            profile = UserProfile(conversationGear = "FRIEND"),
            personality = PersonalityProfile(humor = 0.8f),
            memories = emptyList(),
            recentMessages = emptyList()
        ).replyText
        val assistantReply = engine.getResponse(
            userMessage = prompt,
            profile = UserProfile(conversationGear = "ASSISTANT"),
            personality = PersonalityProfile(directness = 0.9f),
            memories = emptyList(),
            recentMessages = emptyList()
        ).replyText
        val debateReply = engine.getResponse(
            userMessage = prompt,
            profile = UserProfile(conversationGear = "DEBATE"),
            personality = PersonalityProfile(debate = 0.9f),
            memories = emptyList(),
            recentMessages = emptyList()
        ).replyText

        assertNotEquals(friendReply, assistantReply)
        assertNotEquals(assistantReply, debateReply)
        assertNotEquals(friendReply, debateReply)
        assertFalse(friendReply.contains("All systems operational"))
        assertFalse(assistantReply.contains("All systems operational"))
    }

    @Test
    fun `retryLastPrompt after LOCAL KNOWLEDGE reply does not duplicate user message bubble`() = runBlocking<Unit> {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }
        vm.startNewChat()
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.currentSessionId.value.isNotBlank()) return@repeat
            delay(40)
        }
        val sessionId = vm.currentSessionId.value
        assertTrue(sessionId.isNotBlank())

        repository.insertMessage(sessionId = sessionId, sender = "user", text = "Tell me about the CJP protest")
        repository.insertMessage(
            sessionId = sessionId,
            sender = "yuzin",
            text = "I can't look up live updates right now.",
            isLiveGemini = false,
            aiDiagnosticJson = AiDiagnostic.appCheckFailure("403").toJson()
        )
        repeat(25) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.messages.value.size >= 2) return@repeat
            delay(40)
        }

        vm.retryLastPrompt("Tell me about the CJP protest")
        repeat(25) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(30)
        }

        val userOccurrences = repository.getMessagesRawSync(repository.activeOwnerId)
            .count { it.sessionId == sessionId && it.sender == "user" && it.text == "Tell me about the CJP protest" }
        assertEquals("Retrying right below an existing user turn must not duplicate user message", 1, userOccurrences)
    }
}
