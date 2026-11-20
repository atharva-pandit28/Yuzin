package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ProactiveCheckInEngine
import com.example.domain.proactive.ProactiveFollowUpEngine
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderReceiver
import com.example.domain.wake.WakePhraseService
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase12ProactiveCompanionTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    private fun createVm(): YuzinViewModel = YuzinViewModel(app).also { createdViewModels.add(it) }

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
                AppDatabase.MIGRATION_10_11
            )
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        installDatabaseSingletonForReceiver(db)
        ProactiveManager.clearDeliveredCacheForTest()
        ProactiveManager.cancelAllProactiveAlarms(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        ProactiveManager.cancelAllProactiveAlarms(app)
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try {
                it.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun installDatabaseSingletonForReceiver(instance: AppDatabase) {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private fun clearAppDatabaseSingleton() {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, null)
    }

    private fun drainMainAndWaitUntil(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    // 1. Proactive features disabled by default
    @Test
    fun scenario01_proactiveFeaturesDisabledByDefault() = runBlocking {
        val defaults = UserProfile()
        assertFalse(defaults.proactiveEnabled)
        assertFalse(defaults.checkInsEnabled)
        assertFalse(defaults.dailySummaryEnabled)
        assertFalse(defaults.calendarAccessForBriefingEnabled)
        assertFalse(defaults.globalNotificationsPaused)
        assertEquals("LOW", defaults.checkInFrequency)

        assertFalse(ProactiveCheckInEngine.canDeliverCheckInNow(defaults))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, defaults, category = "CHECKIN"))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, defaults, category = "BRIEFING"))
        assertNull(ProactiveManager.scheduleDailyBriefingAlarm(app, defaults))
        assertNull(ProactiveManager.scheduleNextCheckInAlarm(app, defaults))

        val vm = createVm()
        drainMainAndWaitUntil { vm.currentSessionId.value.isNotBlank() }
        vm.sendMessage("I'll finish my assignment tomorrow.")
        drainMainAndWaitUntil { vm.messages.value.count { it.sender == "yuzin" } >= 1 }

        assertNull(vm.pendingFollowUpSuggestion.value)
        assertTrue(repository.getFollowUpsSync().isEmpty())
        assertTrue(repository.getAllRemindersSync().isEmpty())
    }

    // 2. User confirmation required before creating inferred follow-ups
    @Test
    fun scenario02_userConfirmationRequiredBeforeCreatingFollowUps() = runBlocking {
        val now = 1_780_000_000_000L

        val assignment = ProactiveFollowUpEngine.detectCandidate("I'll finish my assignment tomorrow.", now)
        assertNotNull(assignment)
        assertEquals("ASSIGNMENT", assignment!!.category)
        assertTrue(assignment.isTimingUnclear)

        val interview = ProactiveFollowUpEngine.detectCandidate("I have an interview on Friday.", now)
        assertNotNull(interview)
        assertEquals("INTERVIEW", interview!!.category)

        val callAfterWork = ProactiveFollowUpEngine.detectCandidate("I need to call Rahul after work.", now)
        assertNotNull(callAfterWork)
        assertEquals("CALL", callAfterWork!!.category)
        assertTrue(callAfterWork.isTimingUnclear)

        val nextWeekCheck = ProactiveFollowUpEngine.detectCandidate("I will check the job application next week.", now)
        assertNotNull(nextWeekCheck)
        assertEquals("APPLICATION", nextWeekCheck!!.category)
        assertTrue(nextWeekCheck.isTimingUnclear)

        // End-to-end through ViewModel: enables opt-in proactive companion
        val vm = createVm()
        drainMainAndWaitUntil { vm.currentSessionId.value.isNotBlank() }
        vm.setProactiveEnabled(true)
        vm.setCheckInsEnabled(true)
        vm.sendMessage("I have an interview on Friday.")

        // Suggestion card appears, ZERO reminders or follow-ups are committed automatically
        drainMainAndWaitUntil { vm.pendingFollowUpSuggestion.value != null }
        assertNotNull(vm.pendingFollowUpSuggestion.value)
        assertTrue(repository.getFollowUpsSync().isEmpty())
        assertTrue(repository.getAllRemindersSync().isEmpty())

        // User confirms the follow-up explicitly
        vm.confirmPendingFollowUpSuggestion()
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpsSync().isNotEmpty() } }

        val saved = repository.getFollowUpsSync()
        assertEquals(1, saved.size)
        assertEquals("APPROVED", saved.first().status)
        assertTrue(saved.first().isUserApproved)
        assertTrue(repository.getAllRemindersSync().isEmpty())
        assertNull(vm.pendingFollowUpSuggestion.value)
    }

    // 3. Duplicate detection across phrasings, active reminders, and tasks
    @Test
    fun scenario03_duplicateFollowUpDetection() = runBlocking {
        val first = repository.addFollowUp(
            title = "Finish my assignment",
            contextSnippet = "I'll finish my assignment tomorrow.",
            category = "ASSIGNMENT",
            isUserApproved = true
        )
        assertFalse(first.isDuplicate)

        val variant = repository.addFollowUp(
            title = "finishing assignment tomorrow",
            contextSnippet = "I need to finish the assignment",
            category = "ASSIGNMENT",
            isUserApproved = true
        )
        assertTrue(variant.isDuplicate)
        assertEquals(1, repository.getFollowUpsSync().size)

        // Existing active reminder or open task prevents duplicate follow-up
        repository.addReminder("Call Rahul", System.currentTimeMillis() + 3600_000L)
        val callDup = repository.addFollowUp("Call Rahul", category = "CALL", isUserApproved = true)
        assertTrue(callDup.isDuplicate)

        repository.addTask("Submit job application")
        val taskDup = repository.addFollowUp("submit job application", category = "APPLICATION", isUserApproved = true)
        assertTrue(taskDup.isDuplicate)
    }

    // 4. Sensitive and emotional conversations never create follow-ups or notifications
    @Test
    fun scenario04_sensitiveAndEmotionalConversationsFiltered() = runBlocking {
        val sensitiveInputs = listOf(
            "I feel hopeless and depressed, I don't want to live anymore.",
            "I need to schedule therapy after the divorce.",
            "My hospital biopsy results come in tomorrow.",
            "I have to pay back my debt and avoid eviction next week.",
            "I'll update my password and apiKey=AIzaSyDummySecretValue12345 tomorrow."
        )
        sensitiveInputs.forEach { msg ->
            assertTrue("Expected sensitive filter for: $msg", ProactiveFollowUpEngine.isSensitiveConversation(msg))
            assertNull("Expected no follow-up candidate for: $msg", ProactiveFollowUpEngine.detectCandidate(msg))
        }

        val vm = createVm()
        drainMainAndWaitUntil { vm.currentSessionId.value.isNotBlank() }
        vm.setProactiveEnabled(true)
        vm.sendMessage("I'm struggling with panic attacks and therapy tomorrow.")
        drainMainAndWaitUntil { vm.messages.value.count { it.sender == "yuzin" } >= 1 }
        assertNull(vm.pendingFollowUpSuggestion.value)
        assertTrue(repository.getFollowUpsSync().isEmpty())

        // Even check-in selection ignores sensitive confirmed memories
        repository.addMemory(
            MemoryItem(
                category = "Health",
                content = "Hospital diagnosis and medication plan",
                confidence = MemoryCertainty.CONFIRMED.displayName,
                layer = "PROJECT"
            )
        )
        val selected = ProactiveCheckInEngine.selectNextCheckIn(
            profile = UserProfile(proactiveEnabled = true, checkInsEnabled = true),
            followUps = emptyList(),
            tasks = emptyList(),
            memories = repository.getAllMemoriesSync()
        )
        assertNull(selected)
    }

    // 5. Quiet hours suppression and boundary adjustment
    @Test
    fun scenario05_quietHoursSuppressionAndAdjustment() {
        val profile = UserProfile(
            proactiveEnabled = true,
            checkInsEnabled = true,
            dailySummaryEnabled = true,
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursStartMinute = 0,
            quietHoursEndHour = 7,
            quietHoursEndMinute = 0,
            allowUrgentDuringQuietHours = false
        )

        val calLateNight = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 17, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertTrue(ProactiveManager.isCurrentlyInQuietHours(profile, calLateNight.timeInMillis))
        assertFalse(
            ProactiveManager.canDeliverProactiveNotification(
                app,
                profile,
                isUrgent = false,
                category = "BRIEFING",
                nowMillis = calLateNight.timeInMillis
            )
        )

        val adjusted = ProactiveManager.adjustOutOfQuietHours(calLateNight.timeInMillis, profile)
        val adjustedCal = Calendar.getInstance().apply { timeInMillis = adjusted }
        assertEquals(18, adjustedCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, adjustedCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, adjustedCal.get(Calendar.MINUTE))

        val calNoon = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 17, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        assertFalse(ProactiveManager.isCurrentlyInQuietHours(profile, calNoon.timeInMillis))
        assertTrue(
            ProactiveManager.canDeliverProactiveNotification(
                app,
                profile,
                isUrgent = false,
                category = "BRIEFING",
                nowMillis = calNoon.timeInMillis
            )
        )
    }

    // 6. Frequency limits, anti-nagging, and personality-aligned phrasing
    @Test
    fun scenario06_frequencyLimitsAndAntiNagging() {
        val now = 1_780_000_000_000L
        val tenHoursAgo = now - 10L * 3600_000L

        val minimalProfile = UserProfile(
            proactiveEnabled = true,
            checkInsEnabled = true,
            checkInFrequency = "MINIMAL",
            lastCheckInDeliveredEpochMillis = tenHoursAgo
        )
        assertFalse(ProactiveCheckInEngine.canDeliverCheckInNow(minimalProfile, now))

        val lowProfile = minimalProfile.copy(checkInFrequency = "LOW")
        assertFalse(ProactiveCheckInEngine.canDeliverCheckInNow(lowProfile, now))

        val balancedProfile = minimalProfile.copy(checkInFrequency = "BALANCED")
        assertTrue(ProactiveCheckInEngine.canDeliverCheckInNow(balancedProfile, now))

        // Anti-nagging: once an APPROVED follow-up has already been sent once (followUpAttempts >= 1), do not repeat it
        val ignoredFollowUp = ProactiveFollowUp(
            id = 42L,
            title = "Interview on Friday",
            normalizedKey = "interview",
            category = "INTERVIEW",
            status = "APPROVED",
            isUserApproved = true,
            followUpAttempts = 1,
            suggestedTimeEpochMillis = now - 3600_000L,
            ownerId = "local_user"
        )
        val secondAttempt = ProactiveCheckInEngine.selectNextCheckIn(
            profile = balancedProfile,
            followUps = listOf(ignoredFollowUp),
            tasks = emptyList(),
            memories = emptyList(),
            nowMillis = now
        )
        assertNull(secondAttempt)

        // Fresh approved follow-up uses considerate, non-manipulative phrasing
        val freshFollowUp = ignoredFollowUp.copy(followUpAttempts = 0)
        val firstAttempt = ProactiveCheckInEngine.selectNextCheckIn(
            profile = balancedProfile.copy(conversationTone = "Direct & Crisp", directness = 0.9f),
            followUps = listOf(freshFollowUp),
            tasks = emptyList(),
            memories = emptyList(),
            nowMillis = now
        )
        assertNotNull(firstAttempt)
        assertEquals("How did your interview go?", firstAttempt!!.message)
        assertFalse(firstAttempt.message.contains("missed me", ignoreCase = true))
        assertFalse(firstAttempt.message.contains("disappointed", ignoreCase = true))
    }

    // 7. Notification permission denial & Do Not Disturb (DND) handling
    @Test
    fun scenario07_permissionDenialAndDndBlocking() {
        val activeProfile = UserProfile(
            proactiveEnabled = true,
            checkInsEnabled = true,
            dailySummaryEnabled = true,
            quietHoursEnabled = false
        )

        // Denied POST_NOTIFICATIONS blocks all notification delivery
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(ProactiveManager.hasNotificationPermission(app))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, activeProfile, category = "CHECKIN"))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, activeProfile, category = "BRIEFING"))

        // Granted permission, but OS Do Not Disturb active blocks non-urgent proactive notifications
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertTrue(ProactiveManager.isDoNotDisturbActive(app))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, activeProfile, isUrgent = false, category = "BRIEFING"))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, activeProfile, isUrgent = false, category = "CHECKIN"))

        // Granular category toggle off blocks only that category
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        val noBriefing = activeProfile.copy(briefingNotificationsEnabled = false)
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, noBriefing, category = "BRIEFING"))
        assertTrue(ProactiveManager.canDeliverProactiveNotification(app, noBriefing, category = "CHECKIN"))
    }

    // 8. Complete, postpone, dismiss, convert-to-reminder, and convert-to-task actions
    @Test
    fun scenario08_followUpLifecycleActionsAndConversions() = runBlocking {
        val now = System.currentTimeMillis()
        val f1 = repository.addFollowUp("Call Rahul", category = "CALL", isUserApproved = true)
        val f2 = repository.addFollowUp("Submit portfolio", category = "ASSIGNMENT", isUserApproved = true)
        val f3 = repository.addFollowUp("Review notes", category = "PLAN", isUserApproved = true)
        val f4 = repository.addFollowUp("Check job portal", category = "APPLICATION", isUserApproved = true)

        val vm = createVm()
        drainMainAndWaitUntil { vm.currentSessionId.value.isNotBlank() }

        // Complete via ReminderReceiver notification action
        ReminderReceiver().onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_COMPLETE_FOLLOWUP
                putExtra(ProactiveManager.EXTRA_FOLLOWUP_ID, f1.id)
            }
        )
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpById(f1.id)?.status == "COMPLETED" } }
        assertEquals("COMPLETED", repository.getFollowUpById(f1.id)?.status)

        // Postpone via ReminderReceiver -> moves to SNOOZED & respects quiet hours
        ReminderReceiver().onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_POSTPONE_FOLLOWUP
                putExtra(ProactiveManager.EXTRA_FOLLOWUP_ID, f2.id)
            }
        )
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpById(f2.id)?.status == "SNOOZED" } }
        val snoozed = repository.getFollowUpById(f2.id)!!
        assertTrue((snoozed.snoozeUntilEpochMillis ?: 0L) > now)

        // Dismiss persists permanently and never returns in open follow-ups or check-ins
        vm.dismissFollowUp(f3.id)
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpById(f3.id)?.status == "DISMISSED" } }
        assertTrue(repository.getOpenFollowUpsSync().none { it.id == f3.id })

        // Convert to reminder + Convert to task
        val item4 = repository.getFollowUpById(f4.id)!!
        vm.convertFollowUpToReminder(item4, now + 3600_000L)
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpById(f4.id)?.status == "CONVERTED_REMINDER" } }
        assertEquals(1, repository.getAllRemindersSync().size)
        assertNotNull(repository.getFollowUpById(f4.id)?.convertedReminderId)

        val f5 = repository.addFollowUp("Practice presentation", category = "PLAN", isUserApproved = true)
        vm.convertFollowUpToTask(repository.getFollowUpById(f5.id)!!)
        drainMainAndWaitUntil { runBlocking { repository.getFollowUpById(f5.id)?.status == "CONVERTED_TASK" } }
        assertEquals(1, repository.getAllTasksSync().size)
    }

    // 9. Daily briefing content, calendar gating, and same-day notification deduplication
    @Test
    fun scenario09_dailyBriefingContentCalendarGatingAndDedup() = runBlocking {
        val profile = UserProfile(
            proactiveEnabled = true,
            dailySummaryEnabled = true,
            quietHoursEnabled = false,
            calendarAccessForBriefingEnabled = false
        )
        repository.saveUserProfile(profile)

        val calMidday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 15)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        val futureToday = maxOf(calMidday.timeInMillis, System.currentTimeMillis() + 60_000L)
        // Ensure reminder timestamp lands within today's 00:00..23:59
        val todayEnd = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 50)
            set(Calendar.SECOND, 0)
        }.timeInMillis

        repository.addReminder("Pay rent", minOf(futureToday, todayEnd))
        repository.addTask("Finish assignment")
        repository.addFollowUp("Interview follow-up", category = "INTERVIEW", isUserApproved = true)
        repository.addMemory(
            MemoryItem(
                category = "Plans",
                content = "Launch portfolio site this month",
                confidence = MemoryCertainty.CONFIRMED.displayName,
                layer = "PROJECT"
            )
        )

        val summary = ProactiveManager.buildDailySummary(app, repository, profile)
        assertTrue(summary.summaryBody.contains("Finish assignment"))
        assertTrue(summary.summaryBody.contains("Interview follow-up"))
        assertTrue(summary.summaryBody.contains("Launch portfolio site"))
        assertTrue(summary.calendarEvents.isEmpty())
        assertTrue(summary.summaryBody.contains("Calendar: Disabled"))

        // Trigger briefing broadcast -> posts grouped notification & marks today's dateKey
        ReminderReceiver().onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_TRIGGER_DAILY_BRIEFING
            }
        )
        drainMainAndWaitUntil {
            runBlocking { repository.getUserProfileSync().lastDailyBriefingDeliveredDateKey.isNotBlank() }
        }
        val sysNm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val nm = shadowOf(sysNm)
        val firstNotifs = nm.allNotifications
        assertTrue(firstNotifs.any { it.group == ProactiveManager.GROUP_KEY_PROACTIVE })

        // Duplicate same-day trigger should NOT re-post a second notification
        sysNm.cancelAll()
        ReminderReceiver().onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_TRIGGER_DAILY_BRIEFING
            }
        )
        Thread.sleep(150)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(nm.allNotifications.isEmpty())
    }

    // 10. Reboot, timezone change, time change, and app update recovery (without starting wake mic)
    @Test
    fun scenario10_bootTimezoneTimeAndUpdateRecovery() = runBlocking {
        repository.saveUserProfile(
            UserProfile(
                proactiveEnabled = true,
                checkInsEnabled = true,
                dailySummaryEnabled = true,
                quietHoursEnabled = false
            )
        )
        repository.addReminder("Morning stretch", System.currentTimeMillis() + 3600_000L)

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)

        val recoveryActions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
        for (act in recoveryActions) {
            shadowAlarm.scheduledAlarms.clear()
            ReminderReceiver().onReceive(app, Intent(app, ReminderReceiver::class.java).apply { action = act })
            drainMainAndWaitUntil { shadowAlarm.scheduledAlarms.size >= 3 }
            assertTrue("Expected alarms rescheduled for $act", shadowAlarm.scheduledAlarms.size >= 3)
            assertFalse("Proactive recovery must never start background mic", WakePhraseService.isServiceRunning.get())
        }
    }

    // 11. Process recreation / file-backed DB reopen persistence
    @Test
    fun scenario11_processRecreationPersistence() = runBlocking {
        val dbFile = File(app.filesDir, "phase12_persistence_test.db")
        if (dbFile.exists()) dbFile.delete()

        val diskDb1 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        val repo1 = YuzinRepository(diskDb1)
        repo1.saveUserProfile(
            UserProfile(
                proactiveEnabled = true,
                checkInsEnabled = true,
                dailySummaryEnabled = true,
                checkInFrequency = "MINIMAL",
                lastDailyBriefingDeliveredDateKey = "2026-11-17"
            )
        )
        val saved = repo1.addFollowUp("Call mentor", category = "CALL", isUserApproved = true)
        repo1.dismissFollowUp(saved.id)
        diskDb1.close()

        // Reopen fresh instance simulating process restart
        val diskDb2 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        val repo2 = YuzinRepository(diskDb2)
        val restoredProfile = repo2.getUserProfileSync()
        val restoredFollowUps = repo2.getFollowUpsSync()
        assertTrue(restoredProfile.proactiveEnabled)
        assertEquals("MINIMAL", restoredProfile.checkInFrequency)
        assertEquals("2026-11-17", restoredProfile.lastDailyBriefingDeliveredDateKey)
        assertEquals(1, restoredFollowUps.size)
        assertEquals("DISMISSED", restoredFollowUps.first().status)
        diskDb2.close()
        dbFile.delete()
        Unit
    }

    // 12. Immediate pause-all & ownerId privacy isolation
    @Test
    fun scenario12_pauseAllAndOwnerIsolation() = runBlocking {
        val vm = createVm()
        drainMainAndWaitUntil { vm.currentSessionId.value.isNotBlank() }

        vm.setProactiveEnabled(true)
        vm.setCheckInsEnabled(true)
        vm.setDailySummaryEnabled(true)
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        drainMainAndWaitUntil { shadowAlarm.scheduledAlarms.size >= 2 }

        // Pause immediately cancels all proactive alarms and blocks delivery
        vm.setGlobalNotificationsPaused(true)
        drainMainAndWaitUntil { vm.userProfile.value.globalNotificationsPaused }
        drainMainAndWaitUntil { shadowAlarm.scheduledAlarms.isEmpty() }
        assertTrue(shadowAlarm.scheduledAlarms.isEmpty())
        assertFalse(ProactiveCheckInEngine.canDeliverCheckInNow(vm.userProfile.value))
        assertFalse(ProactiveManager.canDeliverProactiveNotification(app, vm.userProfile.value, category = "BRIEFING"))

        // Multi-user / ownerId isolation
        repository.activeOwnerId = "owner_alice"
        repository.addFollowUp("Alice interview", category = "INTERVIEW", isUserApproved = true)
        repository.addTask("Alice private task")

        repository.activeOwnerId = "owner_bob"
        repository.addFollowUp("Bob assignment", category = "ASSIGNMENT", isUserApproved = true)

        val bobFollowUps = repository.getFollowUpsSync("owner_bob")
        val aliceFollowUps = repository.getFollowUpsSync("owner_alice")
        assertEquals(1, bobFollowUps.size)
        assertEquals("Bob assignment", bobFollowUps.first().title)
        assertEquals(1, aliceFollowUps.size)
        assertEquals("Alice interview", aliceFollowUps.first().title)

        val bobSummary = ProactiveManager.buildDailySummary(app, repository, UserProfile(proactiveEnabled = true))
        assertTrue(bobSummary.summaryBody.contains("Bob assignment"))
        assertFalse(bobSummary.summaryBody.contains("Alice interview"))
        assertFalse(bobSummary.summaryBody.contains("Alice private task"))
    }
}
