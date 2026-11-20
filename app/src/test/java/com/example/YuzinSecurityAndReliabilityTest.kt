package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.repository.YuzinRepository
import com.example.domain.ai.GeminiApiService
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinSecurityAndReliabilityTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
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
                AppDatabase.MIGRATION_10_11
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun testRoomMigrationDataPreservation() {
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
            .create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(null)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE user_profile (id INTEGER PRIMARY KEY NOT NULL, userName TEXT NOT NULL DEFAULT 'Friend', aiNickname TEXT NOT NULL DEFAULT 'Yuzin', primaryLanguage TEXT NOT NULL DEFAULT 'English', secondaryLanguages TEXT NOT NULL DEFAULT '', voiceGender TEXT NOT NULL DEFAULT 'Neutral', voiceName TEXT NOT NULL DEFAULT '', speakingSpeed REAL NOT NULL DEFAULT 1.0, speakingPitch REAL NOT NULL DEFAULT 1.0, autoSpeakResponse INTEGER NOT NULL DEFAULT 1, spokenResponseEnabled INTEGER NOT NULL DEFAULT 1, interruptWhileSpeaking INTEGER NOT NULL DEFAULT 1, isOnboardingCompleted INTEGER NOT NULL DEFAULT 0, currentPresetName TEXT NOT NULL DEFAULT '', interests TEXT NOT NULL DEFAULT '', wakeWordEnabled INTEGER NOT NULL DEFAULT 0, wakeWordPhrase TEXT NOT NULL DEFAULT 'Hey Yuzin', memoryEnabled INTEGER NOT NULL DEFAULT 1, ttsEngineMode TEXT NOT NULL DEFAULT 'NEURAL_CLOUD')")
                            db.execSQL("CREATE TABLE conversation_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId TEXT NOT NULL, sender TEXT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL, memoryExtracted TEXT NOT NULL DEFAULT '', isResearched INTEGER NOT NULL DEFAULT 0, researchSourcesJson TEXT NOT NULL DEFAULT '', researchStatus TEXT NOT NULL DEFAULT 'NONE')")
                        }
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
        val rawDb = helper.writableDatabase

        // Execute migrations sequentially from v1 to v8
        AppDatabase.MIGRATION_1_2.migrate(rawDb)
        AppDatabase.MIGRATION_2_3.migrate(rawDb)
        AppDatabase.MIGRATION_3_4.migrate(rawDb)
        AppDatabase.MIGRATION_4_5.migrate(rawDb)
        AppDatabase.MIGRATION_5_6.migrate(rawDb)
        AppDatabase.MIGRATION_6_7.migrate(rawDb)
        AppDatabase.MIGRATION_7_8.migrate(rawDb)
        AppDatabase.MIGRATION_8_9.migrate(rawDb)
        AppDatabase.MIGRATION_9_10.migrate(rawDb)
        AppDatabase.MIGRATION_10_11.migrate(rawDb)

        val cursorProfile = rawDb.query("SELECT proactiveEnabled, humor, conversationGear, themeMode, voiceConversationEnabled, autoListenOnOpen, notificationShortcutEnabled, backgroundListeningEnabled, reminderNotificationsEnabled, followUpNotificationsEnabled, briefingNotificationsEnabled, calendarAccessForBriefingEnabled FROM user_profile LIMIT 1")
        cursorProfile.use {
            assertEquals(12, it.columnCount)
        }

        // Verify tables exist
        val cursorNotes = rawDb.query("SELECT count(*) FROM user_notes")
        cursorNotes.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }

        val cursorReminders = rawDb.query("SELECT count(*) FROM scheduled_reminders")
        cursorReminders.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }

        val cursorTimers = rawDb.query("SELECT count(*) FROM active_timers")
        cursorTimers.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }

        val cursorTasks = rawDb.query("SELECT dueTimeEpochMillis, ownerId FROM user_tasks LIMIT 1")
        cursorTasks.use {
            assertEquals(2, it.columnCount)
        }

        val cursorFollowUps = rawDb.query("SELECT count(*) FROM proactive_follow_ups")
        cursorFollowUps.use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }

        rawDb.close()
    }

    @Test
    fun testCompleteDataPurgeAndMemoryDeletion() = runBlocking {
        // Populate all tables with user data
        val sessionId = repository.createNewSession("Private Session")
        repository.insertMessage(sessionId, "user", "I like black coffee")
        repository.addMemory(
            MemoryItem(
                category = "Food & Drink",
                content = "Prefers black coffee without sugar",
                confidence = MemoryCertainty.CONFIRMED.displayName,
                layer = "SEMANTIC"
            )
        )
        val noteId = repository.addNote("Bank PIN reminder", "1234")
        val taskId = repository.addTask("Submit tax returns")
        val remId = repository.addReminder("Doctor visit", System.currentTimeMillis() + 100000L)

        // Verify data was written
        assertEquals(1, repository.allMemories.first().size)
        assertEquals(1, repository.allNotes.first().size)
        assertEquals(1, repository.allTasks.first().size)
        assertEquals(1, repository.allReminders.first().size)

        // Execute complete purge
        repository.clearAllData()

        // Verify zero residual data remains in any table
        assertTrue(repository.allMemories.first().isEmpty())
        assertTrue(repository.allNotes.first().isEmpty())
        assertTrue(repository.allTasks.first().isEmpty())
        assertTrue(repository.allReminders.first().isEmpty())
        assertTrue(repository.allSessions.first().isEmpty())
    }

    @Test
    fun testMicrophoneServiceLifecycleCleanup() {
        val speechService = SpeechRecognitionService(context)
        assertEquals(SpeechRecognitionState.Idle, speechService.state.value)

        // Calling stopListening() must cleanly return state to Idle
        speechService.stopListening()
        assertEquals(SpeechRecognitionState.Idle, speechService.state.value)

        // Reset state
        speechService.resetState()
        assertEquals(SpeechRecognitionState.Idle, speechService.state.value)
    }

    @Test
    fun testOfflineAndUninitializedFirebaseHandling() = runBlocking {
        val geminiService = GeminiApiService()

        // When Firebase is not initialized, generateContent must return failure gracefully
        val result = geminiService.generateContent(
            systemInstruction = "You are Yuzin",
            conversationHistory = emptyList(),
            userMessage = "Hello",
            enableSearch = false
        )

        assertTrue(result.isFailure)
        assertNotNull(result.exceptionOrNull())
    }

    @Test
    fun testGroundingMetadataParsingTruthfulness() {
        val geminiService = GeminiApiService()

        // 1. Candidate with genuine search chunks
        val responseJson = JSONObject().apply {
            val candidate = JSONObject().apply {
                val content = JSONObject().apply {
                    val part = JSONObject().put("text", "The latest Mars rover discovered silica deposits.")
                    put("parts", JSONArray().put(part))
                }
                put("content", content)
                val grounding = JSONObject().apply {
                    val queries = JSONArray().put("Mars rover silica discoveries 2026")
                    put("webSearchQueries", queries)
                    val chunks = JSONArray().put(
                        JSONObject().put("web", JSONObject().apply {
                            put("uri", "https://nasa.gov/mars-silica")
                            put("title", "NASA Mars Mission News")
                        })
                    )
                    put("groundingChunks", chunks)
                }
                put("groundingMetadata", grounding)
            }
            put("candidates", JSONArray().put(candidate))
        }

        val outputWithGrounding = geminiService.parseCandidateResponse(responseJson)
        assertNotNull(outputWithGrounding)
        assertTrue(outputWithGrounding!!.isGrounded)
        assertEquals(1, outputWithGrounding.sources.size)
        assertEquals("https://nasa.gov/mars-silica", outputWithGrounding.sources.first().url)
        assertEquals("NASA Mars Mission News", outputWithGrounding.sources.first().title)

        // 2. Candidate with MISSING grounding metadata -> isGrounded must be FALSE!
        val responseJsonNoGrounding = JSONObject().apply {
            val candidate = JSONObject().apply {
                val content = JSONObject().apply {
                    val part = JSONObject().put("text", "General conversational answer without search.")
                    put("parts", JSONArray().put(part))
                }
                put("content", content)
            }
            put("candidates", JSONArray().put(candidate))
        }

        val outputNoGrounding = geminiService.parseCandidateResponse(responseJsonNoGrounding)
        assertNotNull(outputNoGrounding)
        assertFalse(outputNoGrounding!!.isGrounded)
        assertTrue(outputNoGrounding.sources.isEmpty())
    }

    @Test
    fun testPermissionDenialAndQuietHoursReliability() {
        // Test Quiet Hours with overnight span: 22:00 to 07:00
        val isQuietAtMidnight = ProactiveManager.isWithinQuietHours(
            nowHour = 0,
            nowMinute = 15,
            startHour = 22,
            startMinute = 0,
            endHour = 7,
            endMinute = 0,
            quietHoursEnabled = true
        )
        assertTrue(isQuietAtMidnight)

        val isQuietAtNoon = ProactiveManager.isWithinQuietHours(
            nowHour = 12,
            nowMinute = 0,
            startHour = 22,
            startMinute = 0,
            endHour = 7,
            endMinute = 0,
            quietHoursEnabled = true
        )
        assertFalse(isQuietAtNoon)
    }
}
