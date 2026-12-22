package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.ModelTier
import com.example.domain.ai.TaskClassification
import com.example.domain.ai.TaskComplexity
import com.example.domain.proactive.AlarmTone
import com.example.domain.proactive.ClockSoundSettings
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderTone
import com.example.domain.proactive.YuzinSoundEngine
import com.google.firebase.ai.type.ThinkingLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase47_5RecoveryTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        YuzinSoundEngine.stopActiveAlert(context)
        context.getSharedPreferences("yuzin_clock_sound_prefs_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // --- 1. Gemini Config & Classification Tests (deterministic / mocked) ---

    @Test
    fun testRecommendedThinkingLevelsPreventUnboundedDefaults() {
        assertEquals(ThinkingLevel.MINIMAL, ModelConfigRegistry.recommendedThinkingLevelFor("gemini-3.5-flash-lite"))
        assertEquals(ThinkingLevel.LOW, ModelConfigRegistry.recommendedThinkingLevelFor("gemini-3.8-flash"))
        assertEquals(ThinkingLevel.LOW, ModelConfigRegistry.recommendedThinkingLevelFor("gemini-4-hydrogen"))
        assertEquals(ThinkingLevel.LOW, ModelConfigRegistry.recommendedThinkingLevelFor("gemini-4-argon"))
    }

    @Test
    fun testResolveProfileSetsExplicitThinkingAndSufficientCasualTokens() {
        val casual = TaskClassification(
            category = AiTaskCategory.CASUAL_CHAT,
            complexity = TaskComplexity.LOW,
            recommendedTier = ModelTier.BALANCED_FLASH,
            requiresLiveSearch = false,
            requiresDeepReasoning = false,
            suggestedTemperature = 0.7f
        )
        val profile = ModelConfigRegistry.resolveProfile(casual, AiBudgetMode.BALANCED, concisePreferred = true)
        assertEquals(ThinkingLevel.LOW, profile.thinkingLevel)
        assertTrue("Casual chat output token cap must leave room for visible reply", profile.maxOutputTokens >= 700)
        assertTrue("Timeout must stay bounded", profile.timeoutMs <= 35_000L)

        val lite = ModelConfigRegistry.resolveProfile(casual, AiBudgetMode.ECONOMY)
        assertEquals(ModelConfigRegistry.MODEL_FAST_LITE, lite.modelName)
        assertEquals(ThinkingLevel.MINIMAL, lite.thinkingLevel)
    }

    @Test
    fun testClassifyExceptionDistinguishesServiceDisabled403FromAppCheck403() {
        val serviceDisabled = Exception("HTTP 403 Forbidden: SERVICE_DISABLED - Firebase AI Logic API has not been used in project")
        val diag1 = GeminiApiService.classifyException(serviceDisabled, isConfigured = true)
        assertEquals(AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE, diag1.code)
        assertEquals(403, diag1.httpStatusCode)

        val billing403 = Exception("403 PERMISSION_DENIED: billing account not enabled")
        val diag2 = GeminiApiService.classifyException(billing403, isConfigured = true)
        assertEquals(AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE, diag2.code)
        assertEquals(403, diag2.httpStatusCode)

        val appCheck = Exception("403 Forbidden: App Check token is invalid")
        val diag3 = GeminiApiService.classifyException(appCheck, isConfigured = true)
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, diag3.code)

        val apiKeyBlocked = Exception("403 API_KEY_SERVICE_BLOCKED: Requests to this API are blocked")
        val diag4 = GeminiApiService.classifyException(apiKeyBlocked, isConfigured = true)
        assertEquals(AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE, diag4.code)
    }

    @Test
    fun testClassifyExceptionCoversAllCoreFailureModes() {
        assertEquals(
            AiDiagnosticCode.FIREBASE_NOT_INITIALIZED,
            GeminiApiService.classifyException(null, null, isConfigured = false).code
        )
        assertEquals(
            AiDiagnosticCode.NETWORK_FAILURE,
            GeminiApiService.classifyException(UnknownHostException("offline"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.REQUEST_TIMEOUT,
            GeminiApiService.classifyException(SocketTimeoutException("timed out"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.QUOTA_EXCEEDED,
            GeminiApiService.classifyException(Exception("429 resource_exhausted"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.MODEL_UNAVAILABLE,
            GeminiApiService.classifyException(Exception("404 model not found"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
            GeminiApiService.classifyException(Exception("401 unauthorized"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.EMPTY_RESPONSE,
            GeminiApiService.classifyException(Exception("Model returned empty response"), isConfigured = true).code
        )
        assertEquals(
            AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
            GeminiApiService.classifyException(Exception("400 invalid_argument"), isConfigured = true).code
        )
    }

    @Test
    fun testTransientRetryableRules() {
        assertTrue(GeminiApiService.isTransientRetryableException(SocketTimeoutException("read timeout")))
        assertTrue(GeminiApiService.isTransientRetryableException(Exception("503 service unavailable")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("403 forbidden")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("401 unauthorized")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("400 invalid_argument")))
        assertFalse(GeminiApiService.isTransientRetryableException(Exception("429 quota exceeded")))
        assertFalse(GeminiApiService.isTransientRetryableException(CancellationException("user cancelled")))
    }

    @Test
    fun testNormalizeMultilingualConversationHistory() {
        val turns = GeminiApiService.normalizeConversationContents(
            conversationHistory = listOf(
                "user" to "Namaste Yuzin",
                "user" to "Mera kal exam hai",
                "model" to "All the best! Kaunsa subject hai?",
                "user" to "Physics revision plan banao"
            ),
            userMessage = "Start with optics"
        )
        assertEquals("user", turns.first().first)
        assertEquals("user", turns.last().first)
        assertTrue(turns.first().second.contains("Namaste"))
        assertTrue(turns.last().second.contains("optics"))
    }

    // --- 2. Bundled Audio Resources & Sound Engine Tests ---

    @Test
    fun testAllBundledRawAudioAssetsExistAndResolve() {
        val names = listOf(
            "yuzin_reminder_chime",
            "yuzin_reminder_soft",
            "yuzin_alarm_tune",
            "yuzin_alarm_classic"
        )
        for (name in names) {
            val uri = YuzinSoundEngine.rawResourceUri(context, name)
            assertNotNull("Bundled raw audio asset missing: $name", uri)
            assertTrue(uri.toString().startsWith("android.resource://${context.packageName}/"))
        }
    }

    @Test
    fun testSoundPreferencesPersistAcrossReload() {
        YuzinSoundEngine.setReminderTone(context, ReminderTone.SOFT)
        YuzinSoundEngine.setAlarmTone(context, AlarmTone.CLASSIC_BELL)
        YuzinSoundEngine.setReminderSoundEnabled(context, false)
        YuzinSoundEngine.setAlarmSoundEnabled(context, true)
        YuzinSoundEngine.setVibrationEnabled(context, false)

        val reloaded = YuzinSoundEngine.ensureLoaded(context)
        assertEquals(ReminderTone.SOFT, reloaded.reminderTone)
        assertEquals(AlarmTone.CLASSIC_BELL, reloaded.alarmTone)
        assertFalse(reloaded.reminderSoundEnabled)
        assertTrue(reloaded.alarmSoundEnabled)
        assertFalse(reloaded.vibrationEnabled)
    }

    @Test
    fun testChannelRoutingMatchesSelectedTonesAndSilentState() {
        assertEquals(
            ProactiveManager.CHANNEL_REMINDERS_CHIME,
            YuzinSoundEngine.reminderChannelIdFor(ClockSoundSettings(reminderTone = ReminderTone.CHIME, reminderSoundEnabled = true))
        )
        assertEquals(
            ProactiveManager.CHANNEL_REMINDERS_SOFT,
            YuzinSoundEngine.reminderChannelIdFor(ClockSoundSettings(reminderTone = ReminderTone.SOFT, reminderSoundEnabled = true))
        )
        assertEquals(
            ProactiveManager.CHANNEL_REMINDERS_SILENT,
            YuzinSoundEngine.reminderChannelIdFor(ClockSoundSettings(reminderTone = ReminderTone.CHIME, reminderSoundEnabled = false))
        )
        assertEquals(
            ProactiveManager.CHANNEL_TIMERS_TUNE,
            YuzinSoundEngine.timerChannelIdFor(ClockSoundSettings(alarmTone = AlarmTone.YUZIN_TUNE, alarmSoundEnabled = true))
        )
        assertEquals(
            ProactiveManager.CHANNEL_TIMERS_CLASSIC,
            YuzinSoundEngine.timerChannelIdFor(ClockSoundSettings(alarmTone = AlarmTone.CLASSIC_BELL, alarmSoundEnabled = true))
        )
        assertEquals(
            ProactiveManager.CHANNEL_TIMERS_SILENT,
            YuzinSoundEngine.timerChannelIdFor(ClockSoundSettings(alarmTone = AlarmTone.YUZIN_TUNE, alarmSoundEnabled = false))
        )
    }

    @Test
    fun testEnsureNotificationChannelsCreatesDistinctSoundChannels() {
        ProactiveManager.ensureNotificationChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_REMINDERS_CHIME))
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_REMINDERS_SOFT))
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_REMINDERS_SILENT))
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_TIMERS_TUNE))
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_TIMERS_CLASSIC))
            assertNotNull(nm.getNotificationChannel(ProactiveManager.CHANNEL_TIMERS_SILENT))
        }
    }

    @Test
    fun testSilentPreviewReturnsFalseAndStopIsIdempotent() {
        assertFalse(YuzinSoundEngine.previewReminderTone(context, ReminderTone.SILENT))
        assertFalse(YuzinSoundEngine.previewAlarmTone(context, AlarmTone.SILENT))
        assertNull(YuzinSoundEngine.resolveReminderToneUri(context, ReminderTone.SILENT))
        assertNull(YuzinSoundEngine.resolveAlarmToneUri(context, AlarmTone.SILENT))
        assertFalse(YuzinSoundEngine.stopActiveAlert(context))
        assertFalse(YuzinSoundEngine.stopActiveAlert(context))
        assertNull(YuzinSoundEngine.activeRinging.value)
    }

    // --- 3. Voice Command Parsing & Ambiguity Clarification ---

    @Test
    fun testAlarmVoiceCommandsAndAmbiguityClarification() {
        val clear = ActionParser.parseCommand("Set an alarm for 6 AM")
        assertNotNull(clear)
        assertEquals(ActionType.SET_ALARM, clear?.actionType)
        assertFalse(clear!!.requiresConfirmation)
        assertEquals("AM", clear.parameters["amPm"])

        val ambiguousEng = ActionParser.parseCommand("Set an alarm for 7")
        assertNotNull(ambiguousEng)
        assertEquals(ActionType.SET_ALARM, ambiguousEng?.actionType)
        assertTrue("Missing AM/PM must ask for confirmation", ambiguousEng!!.requiresConfirmation)
        assertEquals("MISSING_AM_PM", ambiguousEng.parameters["ambiguityReason"])

        val ambiguousHin = ActionParser.parseCommand("7 baje alarm lagao")
        assertNotNull(ambiguousHin)
        assertTrue(ambiguousHin!!.requiresConfirmation)
        assertEquals("MISSING_AM_PM", ambiguousHin.parameters["ambiguityReason"])

        val clearHin = ActionParser.parseCommand("kal subah 6 baje alarm lagao")
        assertNotNull(clearHin)
        assertFalse(clearHin!!.requiresConfirmation)
        assertEquals("AM", clearHin.parameters["amPm"])

        val stopEng = ActionParser.parseCommand("Stop the alarm")
        assertEquals(ActionType.MANAGE_TIMER, stopEng?.actionType)
        assertEquals("STOP_ALARM", stopEng?.parameters?.get("operation"))

        val stopHin = ActionParser.parseCommand("alarm band karo")
        assertEquals(ActionType.MANAGE_TIMER, stopHin?.actionType)
        assertEquals("STOP_ALARM", stopHin?.parameters?.get("operation"))
    }

    @Test
    fun testActionExecutorBlocksAmbiguousAlarmAndExecutesStopAlarm() = runBlocking {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val repo = com.example.data.repository.YuzinRepository(db)
            val baseNow = 1_766_390_500_000L

            val ambiguous = ActionParser.parseCommand("Set an alarm for 8")!!
            val ambResult = ActionExecutor.executeAction(context, ambiguous, repo, baseNow)
            assertFalse(ambResult.isSuccess)
            assertTrue(ambResult.message.contains("AM", ignoreCase = true))

            val stopReq = ActionParser.parseCommand("Silence the alarm")!!
            val stopResult = ActionExecutor.executeAction(context, stopReq, repo, baseNow + 10_000L)
            assertTrue(stopResult.isSuccess)
        } finally {
            db.close()
        }
    }

    @Test
    fun testRecurrenceCalculationAdvancesCleanly() {
        val now = 1_766_390_400_000L // deterministic baseline
        val nextDaily = ProactiveManager.computeNextRecurrenceMillis(now, "DAILY", now)
        assertNotNull(nextDaily)
        assertTrue(nextDaily!! > now)

        val nextWeekly = ProactiveManager.computeNextRecurrenceMillis(now, "WEEKLY", now)
        assertNotNull(nextWeekly)
        assertTrue(nextWeekly!! > nextDaily)

        val nextNone = ProactiveManager.computeNextRecurrenceMillis(now, "NONE", now)
        assertNull(nextNone)
    }
}
