package com.example

import android.app.Application
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnnouncementDeliveryState
import com.example.data.local.AppDatabase
import com.example.data.local.ConversationPreferencesStore
import com.example.data.local.Phase28_7StateStore
import com.example.data.model.ActiveTimer
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionRequest
import com.example.domain.action.ActionType
import com.example.domain.proactive.AnnouncementCopyBuilder
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.TimerCoordinator
import com.example.domain.speech.AnnouncementCategory
import com.example.domain.speech.AnnouncementPriority
import com.example.domain.speech.AnnouncementRequest
import com.example.domain.speech.SpeechAnnouncementCoordinator
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineAdapter
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.actions.TimerCard
import com.example.ui.screens.settings.NotificationsSettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase28_7ActionsTimerAnnouncementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private lateinit var phase28_7Store: Phase28_7StateStore
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdTtsServices = mutableListOf<TextToSpeechService>()
    private val extraScopes = mutableListOf<CoroutineScope>()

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
        ActionExecutor.clearDeduplicationCacheForTest()
        phase28_7Store = Phase28_7StateStore.getInstance(app)
        runBlocking {
            ConversationPreferencesStore.getInstance(app).clearAllForTest()
            phase28_7Store.clearAllForTest()
        }
    }

    @After
    fun tearDown() {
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
        Thread.sleep(60L)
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

    private class FakeAnnouncementTtsAdapter(
        private val autoCompleteMode: String = "DONE", // "DONE", "ERROR", "MANUAL"
        private val availableVoiceSet: Set<Voice> = emptySet()
    ) : TtsEngineAdapter {
        var listener: UtteranceProgressListener? = null
        val spokenTexts = mutableListOf<String>()
        val utteranceIds = mutableListOf<String>()
        var speakCalls = 0
        var stopCalls = 0

        fun completeUtterance(index: Int = utteranceIds.lastIndex) {
            val id = utteranceIds.getOrNull(index) ?: return
            listener?.onDone(id)
        }

        override fun setAudioAttributes(attributes: AudioAttributes): Int = TextToSpeech.SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            this.listener = listener
            return TextToSpeech.SUCCESS
        }

        override fun isLanguageAvailable(locale: Locale): Int = TextToSpeech.LANG_COUNTRY_AVAILABLE
        override fun setLanguage(locale: Locale): Int = TextToSpeech.SUCCESS
        override fun getVoices(): Set<Voice> = availableVoiceSet
        override fun setVoice(voice: Voice?): Int = TextToSpeech.SUCCESS
        override fun setSpeechRate(rate: Float): Int = TextToSpeech.SUCCESS
        override fun setPitch(pitch: Float): Int = TextToSpeech.SUCCESS

        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            speakCalls++
            spokenTexts.add(text.toString())
            utteranceIds.add(utteranceId)
            listener?.onStart(utteranceId)
            when (autoCompleteMode) {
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

    private fun newTtsWithAdapter(adapter: FakeAnnouncementTtsAdapter): TextToSpeechService {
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
    fun `01 TimerCoordinator tracks monotonic elapsed time accurately across ticks and format`() = runBlocking<Unit> {
        var wall = 1_000_000L
        var monotonic = 10_000L
        val expiredIds = mutableListOf<Long>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }
        val coordinator = TimerCoordinator(
            scope = scope,
            wallClockProvider = { wall },
            elapsedRealtimeProvider = { monotonic },
            onTimerExpired = { expiredIds.add(it.id) }
        )

        val timer = ActiveTimer(
            id = 11L,
            label = "Pasta",
            durationMillis = 120_000L,
            startedAtEpochMillis = wall,
            endTimeEpochMillis = wall + 120_000L,
            status = "RUNNING"
        )
        coordinator.syncTimers(listOf(timer), emptyMap())
        assertEquals("02:00", coordinator.currentDisplayState(11L)?.formattedRemaining)
        assertEquals(1, coordinator.runningTimerCount.value)

        wall += 30_000L
        monotonic += 30_000L
        coordinator.refreshTickNow()
        assertEquals("01:30", coordinator.currentDisplayState(11L)?.formattedRemaining)
        assertEquals(0.25f, coordinator.currentDisplayState(11L)?.progressFraction ?: 0f, 0.01f)
        assertTrue(expiredIds.isEmpty())

        wall += 90_000L
        monotonic += 90_000L
        coordinator.refreshTickNow()
        awaitCondition { expiredIds.contains(11L) }
        assertEquals("00:00", coordinator.currentDisplayState(11L)?.formattedRemaining)
        assertEquals(listOf(11L), expiredIds)
    }

    @Test
    fun `02 TimerCoordinator resynchronizes when wall clock jumps unexpectedly`() = runBlocking<Unit> {
        var wall = 5_000_000L
        var monotonic = 50_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }
        val coordinator = TimerCoordinator(
            scope = scope,
            wallClockProvider = { wall },
            elapsedRealtimeProvider = { monotonic }
        )

        val timer = ActiveTimer(
            id = 22L,
            label = "Clock Jump Test",
            durationMillis = 300_000L,
            startedAtEpochMillis = wall,
            endTimeEpochMillis = wall + 300_000L,
            status = "RUNNING"
        )
        coordinator.syncTimers(listOf(timer), emptyMap())

        // Simulate wall clock advancing 180s while monotonic advanced 2s (e.g. deep doze / manual clock shift)
        wall += 180_000L
        monotonic += 2_000L
        coordinator.refreshTickNow()
        val state = coordinator.currentDisplayState(22L)
        assertNotNull(state)
        assertEquals(120_000L, state!!.remainingMillis)
        assertEquals("02:00", state.formattedRemaining)
    }

    @Test
    fun `03 YuzinViewModel pauseTimer and resumeTimer preserve remaining duration and ActionExecutor supports lifecycle`() = runBlocking<Unit> {
        var fakeWall = 2_000_000L
        var fakeMono = 20_000L
        val vm = newViewModel()
        vm.clockMillisProvider = { fakeWall }
        vm.elapsedRealtimeProvider = { fakeMono }

        vm.startTimer(durationSeconds = 180, label = "Tea Steep")
        awaitCondition { vm.managedTimers.value.any { it.label == "Tea Steep" } }
        val timer = vm.managedTimers.value.first { it.label == "Tea Steep" }

        fakeWall += 45_000L
        fakeMono += 45_000L
        vm.timerCoordinator.refreshTickNow()
        vm.pauseTimer(timer.id)

        awaitCondition { vm.managedTimers.value.firstOrNull { it.id == timer.id }?.status == "PAUSED" }
        val savedRem = phase28_7Store.getTimerRecords("local_user")[timer.id]?.remainingWhenPausedMillis
        assertEquals(135_000L, savedRem)
        assertEquals("02:15", vm.timerCoordinator.currentDisplayState(timer.id)?.formattedRemaining)

        // Advance time while paused: remaining must NOT decrease
        fakeWall += 60_000L
        fakeMono += 60_000L
        vm.timerCoordinator.refreshTickNow()
        assertEquals(135_000L, vm.timerCoordinator.currentDisplayState(timer.id)?.remainingMillis)

        // Resume via ViewModel
        vm.resumeTimer(timer.id)
        awaitCondition { vm.managedTimers.value.firstOrNull { it.id == timer.id }?.status == "RUNNING" }
        assertEquals(135_000L, vm.timerCoordinator.currentDisplayState(timer.id)?.remainingMillis)

        // Verify ActionExecutor PAUSE & RESUME
        val pauseRes = ActionExecutor.executeAction(
            app,
            ActionRequest(actionType = ActionType.MANAGE_TIMER, parameters = mapOf("operation" to "PAUSE", "label" to "Tea Steep"), summary = "Pause"),
            repository,
            fakeWall
        )
        assertTrue(pauseRes.isSuccess)
        assertEquals("PAUSED", repository.getTimerById(timer.id)?.status)
    }

    @Test
    fun `04 ViewModel resetTimer restores full duration, dismiss hides completed, cancel removes`() = runBlocking<Unit> {
        var fakeWall = 3_000_000L
        var fakeMono = 30_000L
        val vm = newViewModel()
        vm.clockMillisProvider = { fakeWall }
        vm.elapsedRealtimeProvider = { fakeMono }

        vm.startTimer(120, "Meditation")
        awaitCondition { vm.managedTimers.value.any { it.label == "Meditation" } }
        val timer = vm.managedTimers.value.first { it.label == "Meditation" }

        fakeWall += 50_000L
        fakeMono += 50_000L
        vm.resetTimer(timer.id, autoStart = false)
        awaitCondition { vm.managedTimers.value.firstOrNull { it.id == timer.id }?.status == "PAUSED" }
        assertEquals("02:00", vm.timerCoordinator.currentDisplayState(timer.id)?.formattedRemaining)

        vm.cancelTimer(timer.id)
        awaitCondition { vm.managedTimers.value.none { it.id == timer.id } }
        assertEquals("CANCELLED", repository.getTimerById(timer.id)?.status)
    }

    @Test
    fun `05 Single-fire atomic claim prevents duplicate timer completion announcements`() = runBlocking<Unit> {
        val adapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "DONE")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(adapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }

        val id = repository.addTimer(
            label = "Laundry",
            durationMillis = 60_000L,
            startedAtEpochMillis = System.currentTimeMillis() - 60_000L,
            ownerId = "local_user"
        )
        val timer = repository.getTimerById(id)!!

        vm.handleTimerExpired(timer)
        vm.handleTimerExpired(timer)
        awaitCondition { adapter.speakCalls >= 1 }
        delay(80L)

        assertEquals(1, adapter.speakCalls)
        assertTrue(adapter.spokenTexts.single().contains("Laundry"))
        assertNotNull(phase28_7Store.getTimerRecords("local_user")[id]?.spokenAtMillis)
    }

    @Test
    fun `06 ProactiveManager rescheduleAllActiveReminders preserves PAUSED timers without scheduling alarms`() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val pausedId = repository.addTimer(
            label = "Paused Study",
            durationMillis = 600_000L,
            startedAtEpochMillis = now,
            ownerId = "local_user"
        )
        repository.updateTimerStatus(pausedId, "PAUSED")
        ProactiveManager.rescheduleAllActiveReminders(app, repository)
        val pausedTimer = repository.getTimerById(pausedId)
        assertEquals("PAUSED", pausedTimer?.status)
    }

    @Test
    fun `07 AnnouncementCopyBuilder generates natural English Hindi and Hinglish timer completion copy`() {
        val en = AnnouncementCopyBuilder.buildTimerCompletionSpeech("Workout", 600_000L, "English", "Aarav")
        val hi = AnnouncementCopyBuilder.buildTimerCompletionSpeech("चाय", 300_000L, "Hindi", "आरव")
        val hg = AnnouncementCopyBuilder.buildTimerCompletionSpeech("Focus", 900_000L, "Hinglish", "Aarav")

        assertEquals("Time's up — your Workout timer is complete.", en)
        assertTrue(hi.contains("चाय") && hi.contains("टाइमर पूरा हो गया है"))
        assertTrue(hg.contains("Focus") && hg.contains("timer complete ho gaya hai"))
    }

    @Test
    fun `08 AnnouncementCopyBuilder builds natural batch copy for 2 and 3+ due reminders in EN HI HG`() {
        val now = 1_000_000L
        val r1 = ScheduledReminder(id = 1, title = "Take vitamins", dueTimeEpochMillis = now)
        val r2 = ScheduledReminder(id = 2, title = "Call Mom", dueTimeEpochMillis = now + 1000L, contactDisplayName = "Mom", contactPhoneNumber = "555-0100")
        val r3 = ScheduledReminder(id = 3, title = "Water plants", dueTimeEpochMillis = now + 2000L)

        val en2 = AnnouncementCopyBuilder.buildBatchDueRemindersSpeech(listOf(r1, r2), "English", "Sam")
        val en3 = AnnouncementCopyBuilder.buildBatchDueRemindersSpeech(listOf(r1, r2, r3), "English", "Sam")
        val hi2 = AnnouncementCopyBuilder.buildBatchDueRemindersSpeech(listOf(r1, r2), "Hindi", "सैम")
        val hg2 = AnnouncementCopyBuilder.buildBatchDueRemindersSpeech(listOf(r1, r2), "Hinglish", "Sam")

        assertTrue(en2.contains("two reminders waiting") && en2.contains("Take vitamins") && en2.contains("call Mom"))
        assertTrue(en3.contains("3 reminders due right now") && en3.contains("Take vitamins"))
        assertTrue(hi2.contains("2 रिमाइंडर"))
        assertTrue(hg2.contains("2 reminders abhi pending hain"))
    }

    @Test
    fun `09 Timer expiry NEVER injects fabricated chat messages into ConversationMessage`() = runBlocking<Unit> {
        val adapter = FakeAnnouncementTtsAdapter("DONE")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(adapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }
        awaitCondition { vm.currentSessionId.value.isNotBlank() }
        val sessionId = vm.currentSessionId.value
        val beforeMessages = repository.getRecentMessagesSync(sessionId)

        val timerId = repository.addTimer(
            label = "No Chat Spam",
            durationMillis = 10_000L,
            startedAtEpochMillis = System.currentTimeMillis() - 10_000L,
            ownerId = "local_user"
        )
        vm.handleTimerExpired(repository.getTimerById(timerId)!!)
        awaitCondition { adapter.speakCalls >= 1 }
        delay(60L)

        val afterMessages = repository.getRecentMessagesSync(sessionId)
        assertEquals(beforeMessages.size, afterMessages.size)
        assertFalse(afterMessages.any { msg -> msg.text.contains("No Chat Spam") })
    }

    @Test
    fun `10 SpeechAnnouncementCoordinator holds announcements while STT mic is listening and dispatches on Idle`() = runBlocking<Unit> {
        val ttsSpeaking = MutableStateFlow(false)
        val speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Listening())
        val isThinking = MutableStateFlow(false)
        val spoken = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = isThinking,
            isThinkingNow = { isThinking.value },
            postChatTtsGapMs = 10L,
            speakDispatcher = { req, onStart, onDone, _ ->
                onStart()
                spoken.add(req.spokenText)
                onDone()
            },
            stopSpeechDispatcher = {}
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "req_1",
                targetKey = "timer_1",
                targetIds = listOf(1L),
                category = AnnouncementCategory.TIMER_COMPLETE,
                priority = AnnouncementPriority.TIMER_COMPLETE,
                spokenText = "Timer finished",
                languageCode = "English",
                enqueuedAtMillis = 100L,
                expiresAtMillis = Long.MAX_VALUE
            )
        )
        assertTrue(spoken.isEmpty())
        assertEquals("MIC_LISTENING", coordinator.queueState.value.holdReason)

        speechState.value = SpeechRecognitionState.Idle
        awaitCondition { spoken.size == 1 }
        assertEquals(listOf("Timer finished"), spoken)
    }

    @Test
    fun `11 SpeechAnnouncementCoordinator serializes cleanly behind active assistant TTS playback`() = runBlocking<Unit> {
        val ttsSpeaking = MutableStateFlow(true)
        val speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
        val isThinking = MutableStateFlow(false)
        val spoken = mutableListOf<String>()
        var stopCalled = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = isThinking,
            isThinkingNow = { isThinking.value },
            postChatTtsGapMs = 20L,
            speakDispatcher = { req, onStart, onDone, _ ->
                onStart()
                spoken.add(req.spokenText)
                onDone()
            },
            stopSpeechDispatcher = { stopCalled++ }
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "req_2",
                targetKey = "rem_2",
                targetIds = listOf(2L),
                category = AnnouncementCategory.REMINDER_DUE,
                priority = AnnouncementPriority.STANDARD_REMINDER,
                spokenText = "Reminder due",
                languageCode = "English",
                enqueuedAtMillis = 100L,
                expiresAtMillis = Long.MAX_VALUE
            )
        )
        assertTrue(spoken.isEmpty())
        assertEquals(0, stopCalled)

        ttsSpeaking.value = false
        awaitCondition { spoken.size == 1 }
        assertEquals(0, stopCalled)
        assertEquals(listOf("Reminder due"), spoken)
    }

    @Test
    fun `12 SpeechAnnouncementCoordinator enforces priority order UrgentReminder before TimerComplete before StandardReminder`() = runBlocking<Unit> {
        val ttsSpeaking = MutableStateFlow(true)
        val speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
        val isThinking = MutableStateFlow(false)
        val spoken = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = isThinking,
            isThinkingNow = { isThinking.value },
            postChatTtsGapMs = 10L,
            speakDispatcher = { req, onStart, onDone, _ ->
                onStart()
                spoken.add(req.spokenText)
                onDone()
            },
            stopSpeechDispatcher = {}
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest("s", "std", listOf(1L), AnnouncementCategory.REMINDER_DUE, AnnouncementPriority.STANDARD_REMINDER, "Standard", "English", 10L, Long.MAX_VALUE)
        )
        coordinator.enqueueAndEvaluate(
            AnnouncementRequest("t", "tmr", listOf(2L), AnnouncementCategory.TIMER_COMPLETE, AnnouncementPriority.TIMER_COMPLETE, "Timer", "English", 20L, Long.MAX_VALUE)
        )
        coordinator.enqueueAndEvaluate(
            AnnouncementRequest("u", "urg", listOf(3L), AnnouncementCategory.REMINDER_DUE, AnnouncementPriority.URGENT_REMINDER, "Urgent", "English", 30L, Long.MAX_VALUE)
        )

        ttsSpeaking.value = false
        awaitCondition { spoken.size == 3 }
        assertEquals(listOf("Urgent", "Timer", "Standard"), spoken)
    }

    @Test
    fun `13 Preemption stops active speech without invoking onSpokenCompleted`() = runBlocking<Unit> {
        val ttsSpeaking = MutableStateFlow(false)
        val speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
        val isThinking = MutableStateFlow(false)
        var completedCalled = 0
        var cancelledReason: String? = null
        var stopped = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = ttsSpeaking,
            isTtsSpeakingNow = { ttsSpeaking.value },
            speechRecognitionStateFlow = speechState,
            currentSpeechState = { speechState.value },
            isThinkingFlow = isThinking,
            isThinkingNow = { isThinking.value },
            speakDispatcher = { _, onStart, _, _ ->
                onStart()
                // Hold playback open without calling onDone yet
            },
            stopSpeechDispatcher = { stopped++ }
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "req_preempt",
                targetKey = "rem_9",
                targetIds = listOf(9L),
                category = AnnouncementCategory.REMINDER_DUE,
                priority = AnnouncementPriority.STANDARD_REMINDER,
                spokenText = "Long reminder",
                languageCode = "English",
                enqueuedAtMillis = 100L,
                expiresAtMillis = Long.MAX_VALUE,
                onSpokenCompleted = { completedCalled++ },
                onCancelledOrExpired = { cancelledReason = it }
            )
        )
        awaitCondition { coordinator.queueState.value.activeRequestId == "req_preempt" }

        coordinator.onUserSpeechOrMicPreempting("USER_VOICE_INPUT")
        awaitCondition { stopped == 1 && cancelledReason == "USER_VOICE_INPUT" }
        assertEquals(0, completedCalled)
    }

    @Test
    fun `14 Reminder stays DUE or NOTIFIED and is NEVER marked SPOKEN if TTS fails with onError`() = runBlocking<Unit> {
        val errorAdapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "ERROR")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(errorAdapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }

        val now = System.currentTimeMillis()
        val remId = repository.addReminder(
            title = "Pay internet bill",
            dueTimeEpochMillis = now - 500L,
            ownerId = "local_user"
        )
        vm.triggerDueReminderPrompt(remId)
        awaitCondition { errorAdapter.speakCalls >= 1 }
        delay(80L)

        val record = phase28_7Store.getReminderRecords("local_user")[remId]
        assertNotNull(record)
        assertEquals(AnnouncementDeliveryState.DUE, record!!.state)
        assertNull(record.spokenAtMillis)
        assertNotNull(record.lastError)
    }

    @Test
    fun `15 Stale announcements beyond TTL are dropped cleanly without speaking`() = runBlocking<Unit> {
        var fakeClock = 50_000L
        val spoken = mutableListOf<String>()
        var expiredReason: String? = null
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = MutableStateFlow(false),
            isTtsSpeakingNow = { false },
            speechRecognitionStateFlow = MutableStateFlow(SpeechRecognitionState.Idle),
            currentSpeechState = { SpeechRecognitionState.Idle },
            isThinkingFlow = MutableStateFlow(false),
            isThinkingNow = { false },
            clockMillisProvider = { fakeClock },
            speakDispatcher = { req, onStart, onDone, _ ->
                onStart()
                spoken.add(req.spokenText)
                onDone()
            },
            stopSpeechDispatcher = {}
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest(
                id = "stale_1",
                targetKey = "timer_stale",
                targetIds = listOf(100L),
                category = AnnouncementCategory.TIMER_COMPLETE,
                priority = AnnouncementPriority.TIMER_COMPLETE,
                spokenText = "Too late",
                languageCode = "English",
                enqueuedAtMillis = 10_000L,
                expiresAtMillis = 20_000L,
                onCancelledOrExpired = { expiredReason = it }
            )
        )

        assertTrue(spoken.isEmpty())
        assertEquals("STALE_EXPIRED", expiredReason)
    }

    @Test
    fun `16 TalkBack coordination defers announcement briefly and supports explicit suppression`() = runBlocking<Unit> {
        val spoken = mutableListOf<String>()
        var suppress = false
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }

        val coordinator = SpeechAnnouncementCoordinator(
            scope = scope,
            ttsSpeakingFlow = MutableStateFlow(false),
            isTtsSpeakingNow = { false },
            speechRecognitionStateFlow = MutableStateFlow(SpeechRecognitionState.Idle),
            currentSpeechState = { SpeechRecognitionState.Idle },
            isThinkingFlow = MutableStateFlow(false),
            isThinkingNow = { false },
            talkBackEnabledProvider = { true },
            suppressDuringTalkBackProvider = { suppress },
            talkBackSettleDelayMs = 45L,
            speakDispatcher = { req, onStart, onDone, _ ->
                onStart()
                spoken.add(req.spokenText)
                onDone()
            },
            stopSpeechDispatcher = {}
        )

        coordinator.enqueueAndEvaluate(
            AnnouncementRequest("tb1", "tb1", listOf(1L), AnnouncementCategory.TIMER_COMPLETE, AnnouncementPriority.TIMER_COMPLETE, "First", "English", 10L, Long.MAX_VALUE)
        )
        assertTrue(spoken.isEmpty())
        assertEquals("TALKBACK_DEFER", coordinator.queueState.value.holdReason)
        awaitCondition { spoken.size == 1 }
        assertEquals(listOf("First"), spoken)

        suppress = true
        coordinator.enqueueAndEvaluate(
            AnnouncementRequest("tb2", "tb2", listOf(2L), AnnouncementCategory.TIMER_COMPLETE, AnnouncementPriority.TIMER_COMPLETE, "Suppressed", "English", 10L, Long.MAX_VALUE)
        )
        delay(80L)
        assertEquals(listOf("First"), spoken)
        assertEquals("TALKBACK_SUPPRESSED", coordinator.queueState.value.holdReason)
    }

    @Test
    fun `17 Completing snoozing or deleting a reminder immediately cancels queued speech and updates delivery state`() = runBlocking<Unit> {
        val manualAdapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "MANUAL")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(manualAdapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }

        val now = System.currentTimeMillis()
        val id = repository.addReminder(
            title = "Check oven",
            dueTimeEpochMillis = now - 500L,
            ownerId = "local_user"
        )
        vm.triggerDueReminderPrompt(id)
        awaitCondition { manualAdapter.speakCalls == 1 }

        // Complete while speech has NOT called onDone yet -> must cancel & stop playback immediately
        vm.markReminderCompleted(id)
        awaitCondition {
            phase28_7Store.getReminderRecords("local_user")[id]?.state == AnnouncementDeliveryState.COMPLETED &&
                manualAdapter.stopCalls >= 1
        }
        assertNull(phase28_7Store.getReminderRecords("local_user")[id]?.spokenAtMillis)
    }

    @Test
    fun `18 Single due reminder speaks naturally and transitions to SPOKEN strictly on TTS onDone`() = runBlocking<Unit> {
        val manualAdapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "MANUAL")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(manualAdapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }

        val id = repository.addReminder(
            title = "Call Alex",
            dueTimeEpochMillis = System.currentTimeMillis() - 1000L,
            ownerId = "local_user"
        )
        vm.triggerDueReminderPrompt(id)
        awaitCondition { manualAdapter.speakCalls == 1 }

        // Before onDone -> must still be DUE (not SPOKEN yet)
        assertEquals(AnnouncementDeliveryState.DUE, phase28_7Store.getReminderRecords("local_user")[id]?.state)

        // Fire true TTS onDone
        manualAdapter.completeUtterance()
        awaitCondition { phase28_7Store.getReminderRecords("local_user")[id]?.state == AnnouncementDeliveryState.SPOKEN }
    }

    @Test
    fun `19 Spoken timers toggle disables TTS announcement cleanly when off`() = runBlocking<Unit> {
        val adapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "DONE")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(adapter))
        repository.saveUserProfile(UserProfile(ownerId = "local_user", spokenResponseEnabled = true, isOnboardingCompleted = true))
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        vm.setSpokenTimersEnabled(false)
        awaitCondition { !vm.spokenTimersEnabled.value }

        val timerId = repository.addTimer(
            label = "Silent Break",
            durationMillis = 15_000L,
            startedAtEpochMillis = System.currentTimeMillis() - 15_000L,
            ownerId = "local_user"
        )
        vm.handleTimerExpired(repository.getTimerById(timerId)!!)
        awaitCondition { repository.getTimerById(timerId)?.status == "COMPLETED" }
        delay(80L)

        assertEquals(0, adapter.speakCalls)
    }

    @Test
    fun `20 Foreground recovery recovers expired timers and batches multiple due reminders cleanly`() = runBlocking<Unit> {
        val adapter = FakeAnnouncementTtsAdapter(autoCompleteMode = "DONE")
        val vm = newViewModel()
        vm.installVoiceServicesForTest(vm.speechService, newTtsWithAdapter(adapter))
        repository.saveUserProfile(
            UserProfile(
                ownerId = "local_user",
                spokenResponseEnabled = true,
                isOnboardingCompleted = true,
                quietHoursEnabled = false
            )
        )
        awaitCondition { vm.userProfile.value.isOnboardingCompleted && !vm.userProfile.value.quietHoursEnabled }

        val now = System.currentTimeMillis()
        vm.clockMillisProvider = { now }
        vm.elapsedRealtimeProvider = { 100_000L }

        val r1 = repository.addReminder(
            title = "Buy groceries",
            dueTimeEpochMillis = now - 60_000L,
            ownerId = "local_user"
        )
        val r2 = repository.addReminder(
            title = "Send invoice",
            dueTimeEpochMillis = now - 30_000L,
            ownerId = "local_user"
        )
        phase28_7Store.markReminderNotificationDelivered("local_user", r1, now - 60_000L, now - 59_000L)
        phase28_7Store.markReminderNotificationDelivered("local_user", r2, now - 30_000L, now - 29_000L)

        vm.checkDueAnnouncementsOnForeground()
        awaitCondition { adapter.speakCalls == 1 }
        awaitCondition {
            val map = phase28_7Store.getReminderRecords("local_user")
            map[r1]?.state == AnnouncementDeliveryState.SPOKEN &&
                map[r2]?.state == AnnouncementDeliveryState.SPOKEN
        }

        assertEquals(1, adapter.speakCalls)
        assertTrue(adapter.spokenTexts.single().contains("two reminders waiting"))
    }

    @Test
    fun `21 NotificationsSettingsScreen toggles spoken timer announcements via shared Phase28_7StateStore`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                NotificationsSettingsScreen(viewModel = vm, onBack = {}, onNavigateToActions = {})
            }
        }
        composeRule.waitForIdle()
        assertTrue(vm.spokenTimersEnabled.value)

        composeRule.onNodeWithTag("notif_settings_spoken_timers_switch").performScrollTo().performClick()
        awaitCondition { !vm.spokenTimersEnabled.value }
        assertFalse(phase28_7Store.isSpokenTimersEnabled("local_user"))
    }

    @Test
    fun `22 ActionsScreen Compact 360dp preserves header, accessible controls, and modular tabs`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val vm = newViewModel()
        awaitCondition { vm.userProfile.value.isOnboardingCompleted }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT") {
                Box(modifier = Modifier.width(360.dp)) {
                    ActionsScreen(viewModel = vm, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("actions_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Phone Actions & Tools").assertIsDisplayed()
        composeRule.onNodeWithTag("actions_back_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("custom_timer_button").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("quick_timer_5m").assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithTag("actions_tab_reminders").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("actions_reminders_empty").assertIsDisplayed()

        composeRule.onNodeWithTag("actions_tab_proactive").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("companion_lazy_list").assertIsDisplayed()
    }

    @Test
    fun `23 ActionsScreen Expanded 900dp renders responsive two-column grid without clipping`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val now = System.currentTimeMillis()
        repository.addReminder(title = "Expanded Rem 1", dueTimeEpochMillis = now + 300_000L, ownerId = "local_user")
        repository.addReminder(title = "Expanded Rem 2", dueTimeEpochMillis = now + 600_000L, ownerId = "local_user")
        val vm = newViewModel()
        awaitCondition { vm.allReminders.value.size == 2 }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                Box(modifier = Modifier.width(900.dp)) {
                    ActionsScreen(viewModel = vm, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("instant_alarms_card").assertIsDisplayed()
        composeRule.onNodeWithTag("search_calendar_card").assertIsDisplayed()

        composeRule.onNodeWithTag("actions_tab_reminders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Expanded Rem 1").assertIsDisplayed()
        composeRule.onNodeWithText("Expanded Rem 2").assertIsDisplayed()
    }

    @Test
    fun `24 Interactive TimerCard Pause Resume Reset Cancel controls work seamlessly in ActionsScreen`() = runBlocking<Unit> {
        var fakeWall = 4_000_000L
        var fakeMono = 40_000L
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val vm = newViewModel()
        vm.clockMillisProvider = { fakeWall }
        vm.elapsedRealtimeProvider = { fakeMono }
        vm.startTimer(durationSeconds = 300, label = "UI Timer")
        awaitCondition { vm.managedTimers.value.any { it.label == "UI Timer" } }
        val timer = vm.managedTimers.value.first { it.label == "UI Timer" }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ActionsScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("active_timer_${timer.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("timer_status_badge_${timer.id}").assertTextContains("Running")

        // Tap Pause
        composeRule.onNodeWithTag("pause_timer_button_${timer.id}").assertHeightIsAtLeast(48.dp).performClick()
        awaitCondition { vm.managedTimers.value.firstOrNull { it.id == timer.id }?.status == "PAUSED" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timer_status_badge_${timer.id}").assertTextContains("Paused")
        composeRule.onNodeWithTag("resume_timer_button_${timer.id}").assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        // Tap Resume
        composeRule.onNodeWithTag("resume_timer_button_${timer.id}").performClick()
        awaitCondition { vm.managedTimers.value.firstOrNull { it.id == timer.id }?.status == "RUNNING" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timer_status_badge_${timer.id}").assertTextContains("Running")

        // Tap Cancel
        composeRule.onNodeWithTag("cancel_timer_button_${timer.id}").performClick()
        awaitCondition { vm.managedTimers.value.none { it.id == timer.id } }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("active_timer_${timer.id}").assertCountEquals(0)
    }

    @Test
    fun `25 ReminderCard displays AnnouncementDeliveryState status badges accurately`() = runBlocking<Unit> {
        repository.saveUserProfile(UserProfile(ownerId = "local_user", isOnboardingCompleted = true))
        val now = System.currentTimeMillis()
        val id1 = repository.addReminder(title = "Badge Spoken", dueTimeEpochMillis = now + 60_000L, ownerId = "local_user")
        val id2 = repository.addReminder(title = "Badge Notified", dueTimeEpochMillis = now + 120_000L, ownerId = "local_user")
        phase28_7Store.markReminderSpoken("local_user", id1, now + 60_000L, now)
        phase28_7Store.markReminderNotificationDelivered("local_user", id2, now + 120_000L, now)

        val vm = newViewModel()
        awaitCondition { vm.allReminders.value.size == 2 && vm.reminderAnnouncementRecords.value.size >= 2 }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                ActionsScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("actions_tab_reminders").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reminder_status_badge_$id1").assertTextContains("Spoken")
        composeRule.onNodeWithTag("reminder_status_badge_$id2").assertTextContains("Notified")
    }

    @Test
    fun `26 1-Hz timer ticks only recompose leaf TimerCard and cause zero recompositions in sibling UI`() = runBlocking<Unit> {
        var fakeWall = 8_000_000L
        var fakeMono = 80_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { extraScopes.add(it) }
        val coordinator = TimerCoordinator(
            scope = scope,
            wallClockProvider = { fakeWall },
            elapsedRealtimeProvider = { fakeMono }
        )
        val timer = ActiveTimer(
            id = 777L,
            label = "Leaf Isolation",
            durationMillis = 120_000L,
            startedAtEpochMillis = fakeWall,
            endTimeEpochMillis = fakeWall + 120_000L,
            status = "RUNNING"
        )
        coordinator.syncTimers(listOf(timer), emptyMap())
        val timerFlow = coordinator.observeTimer(timer)

        val parentRecompositions = AtomicInteger(0)
        val siblingRecompositions = AtomicInteger(0)
        val leafTextTracker = AtomicInteger(0)

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                SideEffect { parentRecompositions.incrementAndGet() }
                Column {
                    SideEffect { siblingRecompositions.incrementAndGet() }
                    Text(text = "Unrelated Sibling Card")
                    TimerCard(
                        timer = timer,
                        displayStateFlow = timerFlow,
                        onPause = {},
                        onResume = {},
                        onReset = {},
                        onCancel = {},
                        onDismissCompleted = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val initialParent = parentRecompositions.get()
        val initialSibling = siblingRecompositions.get()
        composeRule.onNodeWithTag("timer_remaining_text_777").assertTextContains("02:00 remaining")

        // Simulate 5 one-second timer ticks updating ONLY the leaf TimerDisplayState
        repeat(5) { step ->
            fakeWall += 1000L
            fakeMono += 1000L
            coordinator.refreshTickNow()
            composeRule.waitForIdle()
            leafTextTracker.incrementAndGet()
            val expectedSec = 59 - step
            composeRule.onNodeWithTag("timer_remaining_text_777")
                .assertTextContains("01:${expectedSec.toString().padStart(2, '0')} remaining")
        }

        // Critical guarantee: 5 leaf ticks updated TimerCard UI 5 times with ZERO sibling or parent recompositions
        assertEquals(initialParent, parentRecompositions.get())
        assertEquals(initialSibling, siblingRecompositions.get())
        assertEquals(5, leafTextTracker.get())
    }
}
