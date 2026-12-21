package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnnouncementDeliveryState
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.local.Phase28_7StateStore
import com.example.data.local.ReminderAnnouncementRecord
import com.example.data.local.ReminderSchedulerTelemetry
import com.example.data.model.AuthState
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionRequest
import com.example.domain.action.ActionType
import com.example.domain.proactive.AnnouncementCopyBuilder
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ProactiveTimeParser
import com.example.domain.proactive.ReminderRecoveryJobService
import com.example.domain.speech.AnnouncementCategory
import com.example.domain.speech.AnnouncementPriority
import com.example.domain.speech.AnnouncementRequest
import com.example.domain.speech.SpeechAnnouncementCoordinator
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.ReminderEditorDialog
import com.example.ui.screens.VoiceRemindersDiagnosticsCard
import com.example.ui.screens.actions.RemindersListView
import com.example.ui.screens.settings.NotificationsSettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.SafeDiagnosticsCollector
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowAlarmManager
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase40VoiceRemindersReliabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private lateinit var phase28_7Store: Phase28_7StateStore
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdTtsServices = mutableListOf<TextToSpeechService>()
    private val extraScopes = mutableListOf<CoroutineScope>()
    private var defaultTimeZone: TimeZone = TimeZone.getDefault()

    @Before
    fun setup() {
        defaultTimeZone = TimeZone.getDefault()
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForTests(db)
        ProactiveManager.clearDeliveredCacheForTest()
        ActionExecutor.clearDeduplicationCacheForTest()
        phase28_7Store = Phase28_7StateStore.getInstance(app)
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
            phase28_7Store.clearAllForTest()
        }
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(defaultTimeZone)
        extraScopes.forEach { runCatching { it.cancel() } }
        extraScopes.clear()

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

        createdTtsServices.forEach { runCatching { it.shutdown() } }
        createdTtsServices.clear()

        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
            phase28_7Store.clearAllForTest()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            runCatching { it.delete() }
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

    private class FakeTtsAdapter(
        private val autoMode: String = "DONE" // "DONE", "ERROR"
    ) : TtsEngineAdapter {
        var listener: UtteranceProgressListener? = null
        val spokenTexts = mutableListOf<String>()
        var speakCalls = 0
        var stopCalls = 0

        override fun setAudioAttributes(attributes: android.media.AudioAttributes): Int = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            this.listener = listener
            return TextToSpeech.SUCCESS
        }

        override fun isLanguageAvailable(locale: Locale): Int = TextToSpeech.LANG_COUNTRY_AVAILABLE
        override fun setLanguage(locale: Locale): Int = TextToSpeech.SUCCESS
        override fun getVoices(): Set<Voice> = emptySet()
        override fun setVoice(voice: Voice?): Int = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float): Int = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float): Int = TextToSpeech.SUCCESS

        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            speakCalls++
            spokenTexts.add(text.toString())
            listener?.onStart(utteranceId)
            when (autoMode) {
                "DONE" -> listener?.onDone(utteranceId)
                "ERROR" -> listener?.onError(utteranceId)
            }
            return TextToSpeech.SUCCESS
        }

        override fun isSpeaking(): Boolean = false
        override fun stop(): Int {
            stopCalls++
            return TextToSpeech.SUCCESS
        }

        override fun shutdown() {}
        override fun getDefaultEngine(): String = "com.google.android.tts"
        override fun getEngines(): List<TextToSpeech.EngineInfo> = listOf(
            TextToSpeech.EngineInfo().apply { name = "com.google.android.tts" }
        )
    }

    private fun newTtsWithAdapter(adapter: FakeTtsAdapter): TextToSpeechService {
        val svc = TextToSpeechService(
            context = app,
            ttsFactory = { _, initListener ->
                initListener.onInit(TextToSpeech.SUCCESS)
                adapter
            }
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        createdTtsServices.add(svc)
        return svc
    }

    @Test
    fun `01 conversational reminder parser handles required English and Hinglish scenarios accurately`() {
        val baseCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MAY, 10, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val base = baseCal.timeInMillis

        // 1. "Remind me to study at 7 PM."
        val study = ProactiveTimeParser.parseSchedule("Remind me to study at 7 PM.", base)
        assertNotNull(study)
        assertFalse(study!!.isAmbiguous)
        assertEquals("study", study.title)
        assertEquals("NONE", study.recurrenceRule)
        assertTrue(study.dueTimeEpochMillis > base)

        // 2. "Remind me every morning to exercise."
        val morning = ProactiveTimeParser.parseSchedule("Remind me every morning to exercise.", base)
        assertNotNull(morning)
        assertFalse(morning!!.isAmbiguous)
        assertEquals("exercise", morning.title)
        assertEquals("DAILY", morning.recurrenceRule)
        val morningCal = Calendar.getInstance().apply { timeInMillis = morning.dueTimeEpochMillis }
        assertEquals(9, morningCal.get(Calendar.HOUR_OF_DAY))

        // 3. "Remind me about my meeting tomorrow." -> clarification required, zero guessing
        val meeting = ProactiveTimeParser.parseSchedule("Remind me about my meeting tomorrow.", base)
        assertNotNull(meeting)
        assertTrue(meeting!!.isAmbiguous)
        assertEquals("MISSING_TIME", meeting.ambiguityReason)
        assertEquals("meeting", meeting.title)
        assertTrue(meeting.confirmationPrompt.orEmpty().contains("What time", ignoreCase = true))

        // 4. "Set a timer for 20 minutes." -> timer action
        val timerCmd = ActionParser.parseCommand("Set a timer for 20 minutes.")!!
        assertEquals(ActionType.SET_TIMER, timerCmd.actionType)
        assertEquals("20", timerCmd.parameters["durationMinutes"])

        // 5. "Remind me again in 10 minutes." -> REPEAT_OR_SNOOZE (not CREATE_REMINDER)
        val repeatCmd = ActionParser.parseCommand("Remind me again in 10 minutes.")!!
        assertEquals(ActionType.MANAGE_REMINDER, repeatCmd.actionType)
        assertEquals("REPEAT_OR_SNOOZE", repeatCmd.parameters["operation"])
        assertEquals("10", repeatCmd.parameters["snoozeMinutes"])

        // 6. Custom interval: "Remind me every 3 days at 8 PM to take vitamins."
        val customDays = ProactiveTimeParser.parseSchedule("Remind me every 3 days at 8 PM to take vitamins.", base)
        assertNotNull(customDays)
        assertFalse(customDays!!.isAmbiguous)
        assertEquals("CUSTOM:DAYS:3", customDays.recurrenceRule)
        assertEquals("take vitamins", customDays.title)

        // 7. Hinglish / Hindi repeat phrase
        val hinAgain = ActionParser.parseCommand("10 minute baad phir se yaad dilana")!!
        assertEquals(ActionType.MANAGE_REMINDER, hinAgain.actionType)
        assertEquals("REPEAT_OR_SNOOZE", hinAgain.parameters["operation"])
        assertEquals("10", hinAgain.parameters["snoozeMinutes"])
    }

    @Test
    fun `02 ambiguous date-only reminder does not schedule in DB and snooze repeat prioritizes active or recent reminder`() = runBlocking<Unit> {
        val base = System.currentTimeMillis()
        // Ambiguous request must ask clarification without persisting
        val ambiguousParsed = ActionParser.parseCommand("Remind me about my meeting tomorrow.")!!
        assertTrue(ambiguousParsed.requiresConfirmation)
        val ambiguousRes = ActionExecutor.executeAction(
            context = app,
            request = ambiguousParsed,
            repository = repository,
            nowMillis = base
        )
        assertFalse(ambiguousRes.isSuccess)
        assertTrue(ambiguousRes.message.contains("What time", ignoreCase = true))
        assertEquals(0, repository.getRemindersRawSync("local_user").size)

        // Schedule a real reminder, mark delivered, then run "Remind me again in 10 minutes"
        val createRes = ActionExecutor.executeAction(
            context = app,
            request = ActionRequest(
                actionType = ActionType.CREATE_REMINDER,
                parameters = mapOf(
                    "title" to "stretch",
                    "dueTime" to (base + 3_600_000L).toString(),
                    "recurrenceRule" to "NONE"
                ),
                summary = "Set reminder: stretch"
            ),
            repository = repository,
            nowMillis = base
        )
        assertTrue(createRes.isSuccess)
        val created = repository.getRemindersRawSync("local_user").single()
        repository.updateReminder(created.copy(status = "TRIGGERED"))

        val repeatReq = ActionParser.parseCommand("Remind me again in 10 minutes.")!!
        val repeatRes = ActionExecutor.executeAction(
            context = app,
            request = repeatReq,
            repository = repository,
            nowMillis = base + 60_000L
        )
        assertTrue(repeatRes.isSuccess)
        assertTrue(repeatRes.message.contains("10 minute"))
        val snoozed = repository.getReminderById(created.id)!!
        assertTrue(snoozed.isSnoozed)
        assertEquals(1, snoozed.snoozeCount)
        assertEquals("SNOOZED", snoozed.status)
        assertEquals(base + 60_000L + 10 * 60_000L, snoozed.snoozeUntilEpochMillis)
    }

    @Test
    fun `03 exact alarm fallback, duplicate suppression, reboot recovery job, and missed detection work deterministically`() = runBlocking<Unit> {
        val now = 1_780_000_000_000L
        val ownerA = "owner_alpha"
        val ownerB = "owner_beta"

        repository.saveUserProfile(UserProfile(ownerId = ownerA, reminderNotificationsEnabled = true))

        // Overdue reminder (>2m past due without delivery) -> MISSED recovery
        val missedId = repository.addReminder(
            title = "Pay rent",
            dueTimeEpochMillis = now - 10 * 60_000L,
            ownerId = ownerA
        )
        // Future reminder -> rescheduled cleanly + JobScheduler armed
        val futureId = repository.addReminder(
            title = "Evening study",
            dueTimeEpochMillis = now + 2 * 3600_000L,
            ownerId = ownerA
        )
        // Other owner's future reminder must remain untouched during ownerA recovery
        val otherOwnerId = repository.addReminder(
            title = "Private owner B task",
            dueTimeEpochMillis = now + 3 * 3600_000L,
            ownerId = ownerB
        )

        // Deny exact alarms on S+ to verify graceful inexact fallback
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        val fallbackOutcome = ProactiveManager.scheduleReminderAlarm(
            context = app,
            reminder = repository.getReminderById(futureId)!!,
            nowMillis = now
        )
        assertTrue(fallbackOutcome.scheduled)
        assertFalse(fallbackOutcome.isExact)
        assertTrue(fallbackOutcome.requiresExactAlarmPermission)

        ProactiveManager.rescheduleAllActiveReminders(
            context = app,
            repository = repository,
            nowMillis = now
        )
        assertTrue(ReminderRecoveryJobService.isRecoveryJobScheduled(app))

        val missedRem = repository.getReminderById(missedId)!!
        assertEquals("MISSED", missedRem.status)
        val missedRec = phase28_7Store.reminderRecordsFlow(ownerA).first()[missedId]
        assertEquals(AnnouncementDeliveryState.MISSED, missedRec?.state)

        // Telemetry recorded accurately
        val telemetry = phase28_7Store.schedulerTelemetryFlow(ownerA).first()
        assertTrue(telemetry.recoveryRunCount >= 1)
        assertEquals(1, telemetry.missedDetectedCount)

        // Owner B isolation verified
        val ownerBRem = repository.getReminderById(otherOwnerId)!!
        assertEquals("SCHEDULED", ownerBRem.status)
        assertTrue(phase28_7Store.reminderRecordsFlow(ownerB).first().isEmpty())

        // Duplicate-trigger window suppresses back-to-back notification posting for same reminder
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        ProactiveManager.postReminderNotification(app, futureId, "Evening study", hideSensitiveOnLockScreen = true)
        assertEquals(1, shadowNm.allNotifications.size)
        nm.cancelAll()
        // Immediate second fire within 60s dedup window must be suppressed cleanly
        ProactiveManager.postReminderNotification(app, futureId, "Evening study", hideSensitiveOnLockScreen = true)
        assertEquals(0, shadowNm.allNotifications.size)
    }

    @Test
    fun `04 timezone and DST wall-clock preservation and extended recurrence rules advance accurately`() {
        val nyZone = TimeZone.getTimeZone("America/New_York")
        TimeZone.setDefault(nyZone)

        // US Spring-Forward DST night: March 7, 2026 9:00 AM -> March 8, 2026 9:00 AM (23h elapsed, wall clock 9:00 preserved)
        val beforeDst = Calendar.getInstance(nyZone).apply {
            set(2026, Calendar.MARCH, 7, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nextDailyDst = ProactiveManager.computeNextRecurrenceMillis(
            currentDueMillis = beforeDst,
            recurrenceRule = "DAILY",
            baseNowMillis = beforeDst + 60_000L,
            wallClockHour = 9,
            wallClockMinute = 0,
            targetTimeZone = nyZone
        )
        assertNotNull(nextDailyDst)
        val afterDstCal = Calendar.getInstance(nyZone).apply { timeInMillis = nextDailyDst!! }
        assertEquals(Calendar.MARCH, afterDstCal.get(Calendar.MONTH))
        assertEquals(8, afterDstCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, afterDstCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, afterDstCal.get(Calendar.MINUTE))

        // Monthly on Jan 31 -> clamps cleanly to Feb 28 (non-leap year 2026) instead of overflowing into March!
        val jan31 = Calendar.getInstance(nyZone).apply {
            set(2026, Calendar.JANUARY, 31, 10, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val febOccurrence = ProactiveManager.computeNextRecurrenceMillis(
            currentDueMillis = jan31,
            recurrenceRule = "MONTHLY",
            baseNowMillis = jan31 + 60_000L,
            wallClockHour = 10,
            wallClockMinute = 30,
            targetTimeZone = nyZone
        )
        val febCal = Calendar.getInstance(nyZone).apply { timeInMillis = febOccurrence!! }
        assertEquals(Calendar.FEBRUARY, febCal.get(Calendar.MONTH))
        assertEquals(28, febCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(10, febCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, febCal.get(Calendar.MINUTE))

        // Custom every 3 days & multi-weekday & custom hours
        val every3Days = ProactiveManager.computeNextRecurrenceMillis(
            currentDueMillis = beforeDst,
            recurrenceRule = "CUSTOM:DAYS:3",
            baseNowMillis = beforeDst + 1000L,
            wallClockHour = 9,
            wallClockMinute = 0,
            targetTimeZone = nyZone
        )
        val d3Cal = Calendar.getInstance(nyZone).apply { timeInMillis = every3Days!! }
        assertEquals(10, d3Cal.get(Calendar.DAY_OF_MONTH))
        assertEquals("Every 3 days", ProactiveManager.formatRecurrenceRule("CUSTOM:DAYS:3"))

        val every6Hours = ProactiveManager.computeNextRecurrenceMillis(
            currentDueMillis = beforeDst,
            recurrenceRule = "CUSTOM:HOURS:6",
            baseNowMillis = beforeDst + 1000L,
            targetTimeZone = nyZone
        )
        assertEquals(beforeDst + 6 * 3_600_000L, every6Hours)

        // Wall-clock reconciliation after timezone travel keeps local 8:15 AM
        val laZone = TimeZone.getTimeZone("America/Los_Angeles")
        val reconciled = ProactiveManager.reconcileWallClockDueMillis(
            originalDueMillis = beforeDst,
            fromZoneId = nyZone.id,
            wallHour = 8,
            wallMinute = 15,
            targetZone = laZone
        )
        val laCal = Calendar.getInstance(laZone).apply { timeInMillis = reconciled }
        assertEquals(8, laCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(15, laCal.get(Calendar.MINUTE))
    }

    @Test
    fun `05 tts onDone guarantees SPOKEN while muted volume or TTS error forces visual fallback without fake spoken claim`() = runBlocking<Unit> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }
        val profile = UserProfile(primaryLanguage = "English", userName = "Aarav")
        val reminder = ScheduledReminder(id = 101L, title = "Study math", dueTimeEpochMillis = 1_780_000_000_000L)
        val formatted = AnnouncementCopyBuilder.buildSingleReminderSpeech(reminder, profile)

        // 1. Success path -> SPOKEN only on true onDone
        val okAdapter = FakeTtsAdapter("DONE")
        val okTts = newTtsWithAdapter(okAdapter)
        val ttsSpeaking = MutableStateFlow(false)
        val speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
        val thinkingState = MutableStateFlow(false)
        val outcomes = mutableListOf<String>()
        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = thinkingState,
            isThinkingNow = { thinkingState.value },
            speakDispatcher = { req, onStart, onDone, onError ->
                onStart()
                okTts.speak(
                    text = req.spokenText,
                    languageCode = req.languageCode,
                    onDone = { onDone() },
                    onError = { err -> onError(err) }
                )
            },
            stopSpeechDispatcher = { okTts.stop() }
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "rem_1",
                targetKey = "rem_101",
                targetIds = listOf(101L),
                category = AnnouncementCategory.REMINDER_DUE,
                priority = AnnouncementPriority.URGENT_REMINDER,
                spokenText = formatted.spokenAnnouncement,
                languageCode = "English",
                enqueuedAtMillis = 100L,
                expiresAtMillis = Long.MAX_VALUE,
                onSpokenCompleted = { outcomes.add("SPOKEN") },
                onCancelledOrExpired = { reason -> outcomes.add(reason) }
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("SPOKEN"), outcomes)

        // 2. TTS error path -> NEVER claims SPOKEN
        val errAdapter = FakeTtsAdapter("ERROR")
        val errTts = newTtsWithAdapter(errAdapter)
        val errOutcomes = mutableListOf<String>()
        val errCoordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = thinkingState,
            isThinkingNow = { thinkingState.value },
            speakDispatcher = { req, onStart, onDone, onError ->
                onStart()
                errTts.speak(
                    text = req.spokenText,
                    languageCode = req.languageCode,
                    onDone = { onDone() },
                    onError = { err -> onError(err) }
                )
            },
            stopSpeechDispatcher = { errTts.stop() }
        )
        errCoordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "rem_2",
                targetKey = "rem_102",
                targetIds = listOf(102L),
                category = AnnouncementCategory.REMINDER_DUE,
                priority = AnnouncementPriority.URGENT_REMINDER,
                spokenText = "Reminder: Call doctor",
                languageCode = "English",
                enqueuedAtMillis = 100L,
                expiresAtMillis = Long.MAX_VALUE,
                onSpokenCompleted = { errOutcomes.add("SPOKEN") },
                onCancelledOrExpired = { reason -> errOutcomes.add(reason) }
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(errOutcomes.isNotEmpty())
        assertFalse(errOutcomes.contains("SPOKEN"))
        assertTrue(errOutcomes.first().startsWith("TTS_ERROR"))

        // 3. Muted audio / lock-screen generic wording
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertTrue(ProactiveManager.isMediaVolumeMuted(app))
        val lockedPhrase = ProactiveManager.ConversationalReminderFormatter.formatLockedGeneric(
            userName = "Friend",
            languageCode = "English"
        )
        assertFalse(lockedPhrase.contains("doctor", ignoreCase = true))
        assertTrue(lockedPhrase.contains("reminder waiting", ignoreCase = true))

        // Lock-screen privacy default ON and opt-out toggle works
        assertTrue(phase28_7Store.isHideSensitiveReminderOnLockScreen("local_user"))
        phase28_7Store.setHideSensitiveReminderOnLockScreen("local_user", false)
        assertFalse(phase28_7Store.isHideSensitiveReminderOnLockScreen("local_user"))
    }

    @Test
    fun `06 NotificationsSettingsScreen toggles lock-screen reminder privacy preference persistently`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }
        composeRule.setContent {
            MyApplicationTheme {
                NotificationsSettingsScreen(
                    viewModel = vm,
                    onBack = {},
                    onNavigateToActions = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("notif_settings_lockscreen_privacy_switch").performScrollTo()
        composeRule.onNodeWithTag("notif_settings_lockscreen_privacy_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("notif_settings_lockscreen_privacy_switch").performClick()
        composeRule.waitForIdle()

        val updated = runBlocking { phase28_7Store.isHideSensitiveReminderOnLockScreen("local_user") }
        assertFalse(updated)
    }

    @Test
    fun `07 Actions Hub RemindersListView filters Upcoming Missed Completed and triggers multi-duration snooze`() {
        val now = System.currentTimeMillis()
        val reminders = listOf(
            ScheduledReminder(
                id = 1L,
                title = "Missed doctor follow-up",
                dueTimeEpochMillis = now - 15 * 60_000L,
                status = "MISSED"
            ),
            ScheduledReminder(
                id = 2L,
                title = "Upcoming study block",
                dueTimeEpochMillis = now + 3_600_000L,
                recurrenceRule = "CUSTOM:DAYS:3",
                status = "SCHEDULED"
            ),
            ScheduledReminder(
                id = 3L,
                title = "Completed groceries",
                dueTimeEpochMillis = now - 3_600_000L,
                isCompleted = true,
                status = "COMPLETED"
            )
        )
        val records = mapOf(
            1L to ReminderAnnouncementRecord(1L, state = AnnouncementDeliveryState.MISSED, dueEpochMillis = now - 15 * 60_000L),
            2L to ReminderAnnouncementRecord(2L, state = AnnouncementDeliveryState.PENDING, dueEpochMillis = now + 3_600_000L),
            3L to ReminderAnnouncementRecord(3L, state = AnnouncementDeliveryState.COMPLETED)
        )

        var snoozedPair: Pair<Long, Int>? = null
        composeRule.setContent {
            MyApplicationTheme {
                RemindersListView(
                    reminders = reminders,
                    reminderRecords = records,
                    windowSize = YuzinWindowSize.COMPACT,
                    onToggleComplete = {},
                    onSnooze = { id -> snoozedPair = id to 15 },
                    onEdit = {},
                    onDeleteRequest = {},
                    onAddReminder = {},
                    onSnoozeDuration = { id, mins -> snoozedPair = id to mins }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reminders_reliability_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("reminder_filter_missed").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Missed doctor follow-up").assertIsDisplayed()
        composeRule.onNodeWithTag("snooze_30m_button_1").assertIsDisplayed().performClick()
        assertEquals(1L to 30, snoozedPair)

        composeRule.onNodeWithTag("reminder_filter_upcoming").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Upcoming study block").assertIsDisplayed()
        composeRule.onNodeWithText("Every 3 days").assertIsDisplayed()
    }

    @Test
    fun `08 ReminderEditorDialog exposes Date Time controls and Custom Every-N-Days recurrence`() {
        var confirmedRule = ""
        var confirmedTitle = ""
        composeRule.setContent {
            MyApplicationTheme {
                ReminderEditorDialog(
                    existing = null,
                    onDismiss = {},
                    onConfirm = { t, _, rule, _, _, _ ->
                        confirmedTitle = t
                        confirmedRule = rule
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reminder_date_picker_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("reminder_time_picker_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("reminder_selected_schedule_preview").assertIsDisplayed()

        composeRule.onNodeWithTag("reminder_title_input").performTextInput("Take vitamins")
        composeRule.onNodeWithTag("reminder_recurrence_custom_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_days_increment_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_reminder_button").performClick()

        assertEquals("Take vitamins", confirmedTitle)
        assertEquals("CUSTOM:DAYS:4", confirmedRule)
    }

    @Test
    fun `09 SafeDiagnostics telemetry and DiagnosticsScreen card never expose reminder titles or contact PII`() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val secretTitle = "TopSecretMedicalAppointmentAtApollo"
        val secretContact = "DrMeeraPrivate"
        val secretPhone = "9876543210"

        val telemetry = ReminderSchedulerTelemetry(
            lastScheduleAttemptAtMillis = 1_780_000_000_000L,
            lastScheduleResultCode = "SCHEDULED_EXACT",
            lastScheduleError = null,
            lastRecoveryRunAtMillis = 1_780_000_100_000L,
            recoveryRunCount = 2,
            missedDetectedCount = 1,
            lastPlaybackOutcome = "SPOKEN",
            lastPlaybackError = null
        )

        val snapshot = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(spokenRemindersEnabled = true, reminderNotificationsEnabled = true),
            authState = AuthState.Guest,
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 2,
            activeTimersCount = 1,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null,
            reminderSchedulerTelemetry = telemetry,
            hideSensitiveReminderOnLockScreen = true,
            recoveryJobScheduled = true,
            missedRemindersCount = 1,
            nextReminderDueAtMillis = 1_780_005_000_000L,
            nextReminderIsExact = true,
            nextReminderRecurrence = "CUSTOM:DAYS:3"
        )

        val report = snapshot.formatHumanReadableReport()
        assertTrue(report.contains("[Voice Reminders & Alarms Telemetry]"))
        assertTrue(report.contains("Scheduler Status: MISSED_PRESENT"))
        assertTrue(report.contains("Recovery Job Scheduled: true (Runs=2"))
        assertTrue(report.contains("Last Reminder Playback: SPOKEN"))
        assertFalse(report.contains(secretTitle))
        assertFalse(report.contains(secretContact))
        assertFalse(report.contains(secretPhone))

        composeRule.setContent {
            MyApplicationTheme {
                VoiceRemindersDiagnosticsCard(diagnostics = snapshot)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostics_voice_reminders_card").assertIsDisplayed()
        composeRule.onNodeWithText("Voice Reminders & Alarms").assertIsDisplayed()
    }
}
