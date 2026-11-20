package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionRegistry
import com.example.domain.action.ActionRequest
import com.example.domain.action.ActionStatus
import com.example.domain.action.ActionType
import com.example.domain.contacts.ContactCandidate
import com.example.domain.contacts.ContactLookupService
import com.example.domain.contacts.ContactPhoneOption
import com.example.domain.contacts.ContactSource
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderReceiver
import com.example.ui.viewmodel.DueCallReminderPrompt
import com.example.ui.viewmodel.PendingContactResolution
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.util.Calendar
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase10AndContactTest {

    private lateinit var app: Application
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    private class FakeContactSource(
        var granted: Boolean = true,
        var contacts: MutableList<ContactCandidate> = mutableListOf()
    ) : ContactSource {
        override fun hasPermission(context: Context): Boolean = granted

        override fun queryAllContactsWithPhones(context: Context): List<ContactCandidate> =
            if (granted) contacts.toList() else emptyList()

        override fun findContactByLookupUriOrId(
            context: Context,
            lookupUri: String,
            fallbackDisplayName: String?
        ): ContactCandidate? {
            if (!granted) return null
            return contacts.find { it.lookupUri == lookupUri }
                ?: fallbackDisplayName?.let { name ->
                    contacts.find { it.displayName.equals(name, ignoreCase = true) }
                }
        }
    }

    private fun morningAnchorMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun contact(
        id: Long,
        name: String,
        vararg phones: Pair<String, String>
    ): ContactCandidate {
        val key = "k$id"
        return ContactCandidate(
            contactId = id,
            lookupKey = key,
            lookupUri = "content://com.android.contacts/contacts/lookup/$key/$id",
            displayName = name,
            phoneNumbers = phones.map { (num, label) ->
                ContactPhoneOption(
                    phoneNumber = num,
                    normalizedNumber = ContactLookupService.normalizePhone(num),
                    label = label
                )
            }
        )
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ActionExecutor.clearDeduplicationCacheForTest()
        ProactiveManager.clearDeliveredCacheForTest()
        ContactLookupService.resetContactSourceForTest()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit { AppDatabase.getInstance(app).clearAllTables() }.get()
        } finally {
            executor.shutdown()
        }
        repository = YuzinRepository(AppDatabase.getInstance(app))
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {}
        }
        createdViewModels.clear()
        ContactLookupService.resetContactSourceForTest()
        ActionExecutor.clearDeduplicationCacheForTest()
        ProactiveManager.clearDeliveredCacheForTest()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainMain(advanceMs: Long = 0L) {
        if (advanceMs > 0L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(advanceMs))
        } else {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private suspend fun waitUntil(timeoutMs: Long = 5000L, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            drainMain()
            if (condition()) return
            Thread.sleep(25L)
        }
        drainMain()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    private suspend fun createViewModel(fixedNow: Long = morningAnchorMillis()): YuzinViewModel {
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.clockMillisProvider = { fixedNow }
        waitUntil { vm.currentSessionId.value.isNotBlank() }
        // Disable auto-speak to prevent real TTS delays and quiet hours to keep notification tests deterministic
        vm.updateProfile(
            UserProfile(
                spokenResponseEnabled = false,
                autoSpeakResponse = false,
                quietHoursEnabled = false
            )
        )
        drainMain()
        return vm
    }

    // =========================================================================
    // PHASE 10 SCENARIO 1: Natural-language parsing across English/Hindi/Hinglish
    // =========================================================================

    @Test
    fun phase10_01_naturalLanguageParsingAcrossAllPromptExamples() {
        val baseNow = morningAnchorMillis()

        // 1. "Remind me to call Mom at 7 PM."
        val r1 = ActionParser.parseCommand("Remind me to call Mom at 7 PM.", baseNow)
        assertNotNull(r1)
        assertEquals(ActionType.CREATE_REMINDER, r1!!.actionType)
        assertFalse(r1.requiresConfirmation)
        assertEquals("true", r1.parameters["isCallReminder"])
        assertEquals("Mom", r1.parameters["contactQueryName"])
        assertTrue(r1.parameters["dueTime"]!!.toLong() > baseNow)

        // 2. "Kal subah 8 baje mujhe uthne ke liye remind karna."
        val r2 = ActionParser.parseCommand("Kal subah 8 baje mujhe uthne ke liye remind karna.", baseNow)
        assertNotNull(r2)
        assertEquals(ActionType.CREATE_REMINDER, r2!!.actionType)
        assertFalse(r2.requiresConfirmation)
        assertTrue(r2.parameters["title"]!!.contains("uthne", ignoreCase = true))
        val cal2 = Calendar.getInstance().apply { timeInMillis = r2.parameters["dueTime"]!!.toLong() }
        assertEquals(8, cal2.get(Calendar.HOUR_OF_DAY))

        // 3. "Remind me to submit my assignment tomorrow." -> missing time clarification
        val r3 = ActionParser.parseCommand("Remind me to submit my assignment tomorrow.", baseNow)
        assertNotNull(r3)
        assertEquals(ActionType.CREATE_REMINDER, r3!!.actionType)
        assertTrue(r3.requiresConfirmation)
        assertEquals("MISSING_TIME", r3.parameters["ambiguityReason"])

        // 4. "What reminders do I have today?"
        val r4 = ActionParser.parseCommand("What reminders do I have today?", baseNow)
        assertNotNull(r4)
        assertEquals(ActionType.MANAGE_REMINDER, r4!!.actionType)
        assertEquals("LIST", r4.parameters["operation"])
        assertEquals("TODAY", r4.parameters["scope"])

        // 5. "Move my gym reminder to 6 PM."
        val r5 = ActionParser.parseCommand("Move my gym reminder to 6 PM.", baseNow)
        assertNotNull(r5)
        assertEquals(ActionType.MANAGE_REMINDER, r5!!.actionType)
        assertEquals("EDIT", r5.parameters["operation"])
        assertEquals("gym", r5.parameters["query"])
        assertFalse(r5.requiresConfirmation)

        // 6. "Cancel my 7 PM reminder." -> destructive confirmation required
        val r6 = ActionParser.parseCommand("Cancel my 7 PM reminder.", baseNow)
        assertNotNull(r6)
        assertEquals(ActionType.MANAGE_REMINDER, r6!!.actionType)
        assertEquals("CANCEL", r6.parameters["operation"])
        assertEquals("7 PM", r6.parameters["query"])
        assertTrue(r6.requiresConfirmation)

        // 7. "Save a note that my project deadline is Friday."
        val r7 = ActionParser.parseCommand("Save a note that my project deadline is Friday.", baseNow)
        assertNotNull(r7)
        assertEquals(ActionType.CREATE_NOTE, r7!!.actionType)
        assertEquals("my project deadline is Friday", r7.parameters["content"])

        // 8. "What tasks are still pending?"
        val r8 = ActionParser.parseCommand("What tasks are still pending?", baseNow)
        assertNotNull(r8)
        assertEquals(ActionType.MANAGE_TASK, r8!!.actionType)
        assertEquals("LIST", r8.parameters["operation"])
        assertEquals("PENDING", r8.parameters["filter"])

        // 9. "Mark my shopping task complete."
        val r9 = ActionParser.parseCommand("Mark my shopping task complete.", baseNow)
        assertNotNull(r9)
        assertEquals(ActionType.MANAGE_TASK, r9!!.actionType)
        assertEquals("COMPLETE", r9.parameters["operation"])
        assertEquals("shopping", r9.parameters["title"])

        // 10. "Start a 15-minute timer."
        val r10 = ActionParser.parseCommand("Start a 15-minute timer.", baseNow)
        assertNotNull(r10)
        assertEquals(ActionType.SET_TIMER, r10!!.actionType)
        assertEquals("15", r10.parameters["durationMinutes"])
        assertEquals("900", r10.parameters["durationSeconds"])

        // 11. "Cancel my timer."
        val r11 = ActionParser.parseCommand("Cancel my timer.", baseNow)
        assertNotNull(r11)
        assertEquals(ActionType.MANAGE_TIMER, r11!!.actionType)
        assertEquals("CANCEL", r11.parameters["operation"])
    }

    // =========================================================================
    // PHASE 10 SCENARIO 2: Ambiguous command clarification flow
    // =========================================================================

    @Test
    fun phase10_02_ambiguousCommandClarificationResolvesInViewModel() = runBlocking {
        val baseNow = morningAnchorMillis()
        val vm = createViewModel(baseNow)

        // Missing time for tomorrow
        vm.sendMessage("Remind me to submit my assignment tomorrow.")
        waitUntil { vm.pendingAction.value != null && vm.messages.value.any { it.sender == "yuzin" } }
        assertEquals(ActionType.CREATE_REMINDER, vm.pendingAction.value!!.actionType)
        assertTrue(vm.messages.value.last { it.sender == "yuzin" }.text.contains("time", ignoreCase = true))

        // Follow-up clarification with exact time
        vm.sendMessage("at 5 PM")
        waitUntil { repository.getAllRemindersSync().isNotEmpty() && vm.pendingAction.value == null }
        val saved = repository.getAllRemindersSync().first()
        assertTrue(saved.title.contains("submit my assignment", ignoreCase = true))
        val cal = Calendar.getInstance().apply { timeInMillis = saved.dueTimeEpochMillis }
        assertEquals(17, cal.get(Calendar.HOUR_OF_DAY))

        // Missing timer duration clarification
        vm.sendMessage("Set a timer")
        waitUntil { vm.pendingAction.value?.actionType == ActionType.SET_TIMER }
        vm.sendMessage("10 minutes")
        waitUntil { repository.getRunningTimersSync().isNotEmpty() && vm.pendingAction.value == null }
        assertEquals(600_000L, repository.getRunningTimersSync().first().durationMillis)
    }

    // =========================================================================
    // PHASE 10 SCENARIO 3 & 4: Reminder create, edit/reschedule, complete, cancel
    // =========================================================================

    @Test
    fun phase10_03_04_reminderCreationEditRescheduleCompleteAndCancel() = runBlocking {
        val baseNow = morningAnchorMillis()
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val vm = createViewModel(baseNow)

        // Create reminder at 7 PM
        vm.sendMessage("Remind me to go to gym at 7 PM")
        waitUntil { repository.getActiveRemindersSync().size == 1 }
        val created = repository.getActiveRemindersSync().first()
        assertTrue(created.title.contains("gym", ignoreCase = true))
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

        // Move gym reminder to 6 PM
        vm.sendMessage("Move my gym reminder to 6 PM")
        waitUntil {
            val r = repository.getReminderById(created.id)
            r != null && Calendar.getInstance().apply { timeInMillis = r.dueTimeEpochMillis }.get(Calendar.HOUR_OF_DAY) == 18
        }

        // Complete via Manage Reminder
        val completeRes = ActionExecutor.executeAction(
            app,
            ActionParser.parseCommand("Mark my gym reminder complete", baseNow)!!,
            repository,
            baseNow + 5000L
        )
        assertTrue(completeRes.isSuccess)
        assertTrue(repository.getReminderById(created.id)!!.isCompleted)

        // Create another reminder for 7 PM and cancel it with confirmation gate
        val r7pm = ActionParser.parseCommand("Remind me to stretch at 7 PM", baseNow)!!
        val resCreate = ActionExecutor.executeAction(app, r7pm, repository, baseNow + 10_000L)
        assertTrue(resCreate.isSuccess)
        val activeBeforeCancel = repository.getActiveRemindersSync()
        assertEquals(1, activeBeforeCancel.size)

        vm.sendMessage("Cancel my 7 PM reminder.")
        waitUntil { vm.pendingAction.value != null }
        // Must still be active before confirmation
        assertEquals(1, repository.getActiveRemindersSync().size)

        vm.sendMessage("yes")
        waitUntil { repository.getActiveRemindersSync().isEmpty() && vm.pendingAction.value == null }
        val cancelled = repository.getReminderById(activeBeforeCancel.first().id)!!
        assertTrue(cancelled.isCompleted)
        assertEquals("CANCELLED", cancelled.status)
    }

    // =========================================================================
    // PHASE 10 SCENARIO 5: Persistence across database close and reopen
    // =========================================================================

    @Test
    fun phase10_05_persistenceAcrossDatabaseCloseAndReopen() = runBlocking {
        val dbFile = File(app.filesDir, "yuzin_persistence_test.db")
        if (dbFile.exists()) dbFile.delete()

        val future = morningAnchorMillis() + 3_600_000L
        val db1 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.name)
            .allowMainThreadQueries()
            .build()
        val repo1 = YuzinRepository(db1)

        val remId = repo1.addReminder(
            title = "call Rahul Sharma",
            dueTimeEpochMillis = future,
            contactLookupUri = "content://contacts/1",
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "9876543210"
        )
        val timerId = repo1.addTimer("Pasta", 300_000L, morningAnchorMillis())
        val noteId = repo1.addNote("Deadline", "Project deadline is Friday")
        val taskId = repo1.addTask("Shopping", dueTimeEpochMillis = future)
        db1.close()

        // Reopen DB from disk
        val db2 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.name)
            .allowMainThreadQueries()
            .build()
        try {
            val repo2 = YuzinRepository(db2)
            val loadedRem = repo2.getReminderById(remId)
            assertNotNull(loadedRem)
            assertEquals("Rahul Sharma", loadedRem!!.contactDisplayName)
            assertEquals("9876543210", loadedRem.contactPhoneNumber)
            assertEquals("content://contacts/1", loadedRem.contactLookupUri)

            val loadedTimer = repo2.getTimerById(timerId)
            assertNotNull(loadedTimer)
            assertEquals("Pasta", loadedTimer!!.label)
            assertEquals("RUNNING", loadedTimer.status)

            val loadedNotes = repo2.searchNotes("Friday")
            assertEquals(1, loadedNotes.size)
            assertEquals(noteId, loadedNotes.first().id)

            val loadedTasks = repo2.getAllTasksSync()
            assertEquals(1, loadedTasks.size)
            assertEquals(taskId, loadedTasks.first().id)
            assertEquals(future, loadedTasks.first().dueTimeEpochMillis)
        } finally {
            db2.close()
            dbFile.delete()
        }
    }

    // =========================================================================
    // PHASE 10 SCENARIO 6 & 7: Notification creation + Reboot & Timezone restore
    // =========================================================================

    @Test
    fun phase10_06_07_notificationCreationAndRebootTimezoneRestoration() = runBlocking {
        repository.saveUserProfile(UserProfile(quietHoursEnabled = false))
        val now = System.currentTimeMillis()
        val futureRem = now + 7_200_000L
        val futureTimerMs = 600_000L
        val remId = repository.addReminder("Pay electricity bill", futureRem)
        val timerId = repository.addTimer("Tea Timer", futureTimerMs, now)

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Simulate device reboot & timezone change
        val receiver = ReminderReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        waitUntil { Shadows.shadowOf(alarmManager).scheduledAlarms.size >= 2 }

        val countAfterBoot = Shadows.shadowOf(alarmManager).scheduledAlarms.size
        assertTrue(countAfterBoot >= 2)

        receiver.onReceive(app, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        drainMain(200L)

        // Trigger reminder notification via ReminderReceiver
        assertTrue("POST_NOTIFICATIONS should be granted in test", ProactiveManager.hasNotificationPermission(app))
        receiver.onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_TRIGGER_REMINDER
                putExtra(ProactiveManager.EXTRA_REMINDER_ID, remId)
                putExtra(ProactiveManager.EXTRA_REMINDER_TITLE, "Pay electricity bill")
            }
        )
        waitUntil { repository.getReminderById(remId)?.status == "DELIVERED" }
        waitUntil { Shadows.shadowOf(nm).getNotification(remId.toInt()) != null }
        val posted = Shadows.shadowOf(nm).getNotification(remId.toInt())
        assertNotNull(posted)

        // Verify timer completion notification
        receiver.onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_TRIGGER_TIMER
                putExtra(ProactiveManager.EXTRA_TIMER_ID, timerId)
                putExtra(ProactiveManager.EXTRA_TIMER_LABEL, "Tea Timer")
            }
        )
        waitUntil { repository.getTimerById(timerId)?.status == "COMPLETED" }
        assertTrue(Shadows.shadowOf(nm).allNotifications.isNotEmpty())
    }

    // =========================================================================
    // PHASE 10 SCENARIO 8: Denied exact alarm permission graceful fallback
    // =========================================================================

    @Test
    fun phase10_08_exactAlarmPermissionDeniedFallsBackHonestly() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(ProactiveManager.canScheduleExactAlarms(app))

        val baseNow = morningAnchorMillis()
        val req = ActionParser.parseCommand("Remind me to take medicine at 7 PM", baseNow)!!
        val res = ActionExecutor.executeAction(app, req, repository, baseNow)

        assertTrue("Approximate fallback should still save reminder", res.isSuccess)
        assertTrue(res.message.contains("approximate alarm", ignoreCase = true))
        assertEquals(Manifest.permission.SCHEDULE_EXACT_ALARM, res.requiresPermission)
    }

    // =========================================================================
    // PHASE 10 SCENARIO 9: Countdown timer start, check remaining, cancel
    // =========================================================================

    @Test
    fun phase10_09_timerStartCheckAndCancel() = runBlocking {
        val baseNow = morningAnchorMillis()

        val startReq = ActionParser.parseCommand("Start a 15-minute timer.", baseNow)!!
        val startRes = ActionExecutor.executeAction(app, startReq, repository, baseNow)
        assertTrue(startRes.isSuccess)
        assertEquals(1, repository.getRunningTimersSync().size)

        // 5 minutes elapsed -> check remaining
        val checkReq = ActionParser.parseCommand("How much time is left on my timer?", baseNow + 300_000L)!!
        val checkRes = ActionExecutor.executeAction(app, checkReq, repository, baseNow + 300_000L)
        assertTrue(checkRes.isSuccess)
        assertTrue(checkRes.message.contains("10 minute", ignoreCase = true))

        // Cancel timer
        val cancelReq = ActionParser.parseCommand("Cancel my timer.", baseNow + 310_000L)!!
        val cancelRes = ActionExecutor.executeAction(app, cancelReq, repository, baseNow + 310_000L)
        assertTrue(cancelRes.isSuccess)
        assertTrue(repository.getRunningTimersSync().isEmpty())
    }

    // =========================================================================
    // PHASE 10 SCENARIO 10 & 11: Notes (create, search, edit) & Tasks (complete, deadline)
    // =========================================================================

    @Test
    fun phase10_10_11_notesAndTasksLifecycle() = runBlocking {
        val baseNow = morningAnchorMillis()

        // Create note
        val noteReq = ActionParser.parseCommand("Save a note that my project deadline is Friday", baseNow)!!
        assertTrue(ActionExecutor.executeAction(app, noteReq, repository, baseNow).isSuccess)

        // Search note
        val searchReq = ActionParser.parseCommand("Search my notes for deadline", baseNow + 5000L)!!
        val searchRes = ActionExecutor.executeAction(app, searchReq, repository, baseNow + 5000L)
        assertTrue(searchRes.isSuccess)
        assertTrue(searchRes.message.contains("Friday"))

        // Edit note
        val editReq = ActionParser.parseCommand("Edit my deadline note to Monday afternoon", baseNow + 10_000L)!!
        val editRes = ActionExecutor.executeAction(app, editReq, repository, baseNow + 10_000L)
        assertTrue(editRes.isSuccess)
        assertEquals("Monday afternoon", repository.getAllNotesSync().first().content)

        // Add task, update deadline, mark complete
        val addTaskReq = ActionParser.parseCommand("Add shopping to my task list", baseNow)!!
        assertTrue(ActionExecutor.executeAction(app, addTaskReq, repository, baseNow).isSuccess)

        val deadlineReq = ActionParser.parseCommand("Set deadline for shopping task to tomorrow at 5 PM", baseNow + 5000L)!!
        val deadlineRes = ActionExecutor.executeAction(app, deadlineReq, repository, baseNow + 5000L)
        assertTrue(deadlineRes.isSuccess)
        assertNotNull(repository.getAllTasksSync().first().dueTimeEpochMillis)

        val completeTaskReq = ActionParser.parseCommand("Mark my shopping task complete.", baseNow + 10_000L)!!
        assertTrue(ActionExecutor.executeAction(app, completeTaskReq, repository, baseNow + 10_000L).isSuccess)
        assertTrue(repository.getAllTasksSync().first().isCompleted)
    }

    // =========================================================================
    // PHASE 10 SCENARIO 12, 13, 14: Deduplication, Failures/Redaction, Confirmations
    // =========================================================================

    @Test
    fun phase10_12_13_14_dedupFailuresRedactionAndDestructiveConfirmations() = runBlocking {
        val baseNow = morningAnchorMillis()

        // 12. Repository reminder dedup within 60s
        val id1 = repository.addReminder("Drink water", baseNow + 600_000L)
        val id2 = repository.addReminder("Drink water", baseNow + 610_000L)
        assertEquals(id1, id2)

        // ActionExecutor 4s dedup
        val noteReq = ActionRequest(
            actionType = ActionType.CREATE_NOTE,
            parameters = mapOf("title" to "Test", "content" to "One"),
            summary = "Save Note"
        )
        assertTrue(ActionExecutor.executeAction(app, noteReq, repository, baseNow).isSuccess)
        assertFalse(ActionExecutor.executeAction(app, noteReq, repository, baseNow + 1000L).isSuccess)

        // 13. Failed action reporting (past time, missing target)
        val pastReq = ActionParser.parseCommand("Remind me to pay rent yesterday", baseNow)!!
        val pastRes = ActionExecutor.executeAction(app, pastReq, repository, baseNow)
        assertFalse(pastRes.isSuccess)
        assertTrue(pastRes.message.contains("past", ignoreCase = true))

        val missingTaskRes = ActionExecutor.executeAction(
            app,
            ActionParser.parseCommand("Mark my nonExistentTask task complete", baseNow)!!,
            repository,
            baseNow
        )
        assertFalse(missingTaskRes.isSuccess)

        // Sensitive contact parameters & secrets redacted in ActionHistoryItem logs
        val fakeSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(contact(101L, "Rahul", "9876543210" to "Mobile"))
        )
        ContactLookupService.contactSource = fakeSource
        val vm = createViewModel(baseNow)
        vm.sendMessage("Remind me to call Rahul at 4 PM")
        waitUntil { repository.getActiveRemindersSync().any { it.contactDisplayName == "Rahul" } }
        val history = repository.allActionHistory.first()
        assertFalse(
            "Phone number must not be stored in ActionHistoryItem.parametersJson",
            history.any { it.parametersJson.contains("9876543210") }
        )

        // 14. Destructive confirmation enforcement across Delete Note, Delete Task, Cancel Reminder, Share Text
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.MANAGE_TASK, mapOf("operation" to "DELETE")))
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.MANAGE_NOTE, mapOf("operation" to "DELETE")))
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.MANAGE_REMINDER, mapOf("operation" to "CANCEL")))
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.SHARE_TEXT, emptyMap()))

        repository.addNote("Secret", "Do not delete until confirmed")
        vm.sendMessage("Delete my Secret note")
        waitUntil { vm.pendingAction.value?.actionType == ActionType.MANAGE_NOTE }
        assertEquals(ActionStatus.PENDING_CONFIRMATION.name, repository.allActionHistory.first().first().status)
        // Before confirm -> note still exists
        assertTrue(repository.getAllNotesSync().any { it.title == "Secret" })
        // Cancel instead of confirming -> note preserved
        vm.sendMessage("cancel")
        waitUntil { vm.pendingAction.value == null }
        assertTrue(repository.getAllNotesSync().any { it.title == "Secret" })
    }

    // =========================================================================
    // SECTION 11 SCENARIO 1: Single contact match (English + Hinglish)
    // =========================================================================

    @Test
    fun section11_01_singleContactMatchLinksAndPersists() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(
                contact(1L, "Rahul Sharma", "0189928637" to "Mobile"),
                contact(2L, "Mom", "+919811112222" to "Home"),
                contact(3L, "Papa", "+919822223333" to "Mobile")
            )
        )
        val vm = createViewModel(baseNow)

        // Exact prompt example: "Yuzin, remind me to call Rahul at 4 PM."
        vm.sendMessage("Yuzin, remind me to call Rahul at 4 PM.")
        waitUntil { repository.getActiveRemindersSync().size == 1 }
        val r1 = repository.getActiveRemindersSync().first()
        assertEquals("Rahul Sharma", r1.contactDisplayName)
        assertEquals("0189928637", r1.contactPhoneNumber)
        assertNotNull(r1.contactLookupUri)

        // Named part-of-day: "Remind me to call Mom tomorrow morning."
        vm.sendMessage("Remind me to call Mom tomorrow morning.")
        waitUntil { repository.getActiveRemindersSync().size == 2 }
        val r2 = repository.getActiveRemindersSync().first { it.contactDisplayName == "Mom" }
        assertEquals("+919811112222", r2.contactPhoneNumber)

        // Hinglish: "Kal subah 9 baje Papa ko call karne ka reminder lagao"
        vm.sendMessage("Kal subah 9 baje Papa ko call karne ka reminder lagao")
        waitUntil { repository.getActiveRemindersSync().size == 3 }
        val r3 = repository.getActiveRemindersSync().first { it.contactDisplayName == "Papa" }
        assertEquals("+919822223333", r3.contactPhoneNumber)
    }

    // =========================================================================
    // SECTION 11 SCENARIO 2: Multiple matching contacts & duplicate display names
    // =========================================================================

    @Test
    fun section11_02_multipleContactsIncludingDuplicateNamesDisambiguates() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(
                contact(10L, "Rahul Sharma", "0189928637" to "Mobile"),
                contact(11L, "Rahul Sharma", "9999900001" to "Work")
            )
        )
        val vm = createViewModel(baseNow)

        vm.sendMessage("Yuzin, remind me to call Rahul at 4 PM.")
        waitUntil { vm.pendingContactResolution.value is PendingContactResolution.DisambiguateContact }
        val pending = vm.pendingContactResolution.value as PendingContactResolution.DisambiguateContact
        assertEquals(2, pending.candidates.size)
        assertTrue(repository.getActiveRemindersSync().isEmpty())

        // User chooses option 2 via chat reply
        vm.sendMessage("2")
        waitUntil { repository.getActiveRemindersSync().size == 1 && vm.pendingContactResolution.value == null }
        val saved = repository.getActiveRemindersSync().first()
        assertEquals("Rahul Sharma", saved.contactDisplayName)
        assertEquals("9999900001", saved.contactPhoneNumber)
    }

    // =========================================================================
    // SECTION 11 SCENARIO 3: Single contact with multiple phone numbers
    // =========================================================================

    @Test
    fun section11_03_singleContactMultiplePhoneNumbersDisambiguates() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(
                contact(
                    20L,
                    "Rahul Verma",
                    "9810000001" to "Mobile",
                    "01122334455" to "Work"
                )
            )
        )
        val vm = createViewModel(baseNow)

        vm.sendMessage("Remind me to call Rahul at 4 PM")
        waitUntil { vm.pendingContactResolution.value is PendingContactResolution.DisambiguateNumber }
        val pending = vm.pendingContactResolution.value as PendingContactResolution.DisambiguateNumber
        assertEquals(2, pending.candidate.phoneNumbers.size)

        vm.selectContactPhoneNumber(pending.candidate, pending.candidate.phoneNumbers[1])
        waitUntil { repository.getActiveRemindersSync().size == 1 && vm.pendingContactResolution.value == null }
        val saved = repository.getActiveRemindersSync().first()
        assertEquals("01122334455", saved.contactPhoneNumber)
    }

    // =========================================================================
    // SECTION 11 SCENARIO 4: No matching contact -> manual number OR normal reminder
    // =========================================================================

    @Test
    fun section11_04_noMatchOffersManualNumberOrNormalReminder() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(granted = true, contacts = mutableListOf())
        val vm = createViewModel(baseNow)

        // Branch A: Save with manually provided number
        vm.sendMessage("Remind me to call Vikram at 4 PM")
        waitUntil { vm.pendingContactResolution.value is PendingContactResolution.NoMatchChoice }
        vm.submitManualContactNumber("+91 98765 43210")
        waitUntil { repository.getActiveRemindersSync().size == 1 && vm.pendingContactResolution.value == null }
        val manualRem = repository.getActiveRemindersSync().first()
        assertEquals("+91 98765 43210", manualRem.contactPhoneNumber)
        assertNull(manualRem.contactLookupUri)

        // Branch B: Save normal reminder without contact details
        vm.sendMessage("Remind me to call Neha at 6 PM")
        waitUntil { vm.pendingContactResolution.value is PendingContactResolution.NoMatchChoice }
        vm.saveReminderWithoutContact()
        waitUntil { repository.getActiveRemindersSync().size == 2 && vm.pendingContactResolution.value == null }
        val plainRem = repository.getActiveRemindersSync().first { it.title.contains("Neha") }
        assertNull(plainRem.contactPhoneNumber)
        assertNull(plainRem.contactLookupUri)
    }

    // =========================================================================
    // SECTION 11 SCENARIO 5: READ_CONTACTS permission denied gracefully handled
    // =========================================================================

    @Test
    fun section11_05_contactsPermissionDeniedGracefulFallback() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(
            granted = false,
            contacts = mutableListOf(contact(1L, "Rahul", "0189928637" to "Mobile"))
        )
        val vm = createViewModel(baseNow)

        vm.sendMessage("Remind me to call Rahul at 4 PM")
        waitUntil {
            vm.pendingContactResolution.value is PendingContactResolution.AwaitingPermission &&
                vm.messages.value.any { it.sender == "yuzin" }
        }
        val rationaleMsg = vm.messages.value.last { it.sender == "yuzin" }.text
        assertTrue(rationaleMsg.contains("READ_CONTACTS") || rationaleMsg.contains("Contacts permission"))

        // User denies permission
        vm.onContactsPermissionResult(granted = false)
        waitUntil { vm.pendingContactResolution.value is PendingContactResolution.NoMatchChoice }
        val noMatch = vm.pendingContactResolution.value as PendingContactResolution.NoMatchChoice
        assertTrue(noMatch.permissionDenied)

        // Can still save a normal reminder without contact
        vm.saveReminderWithoutContact()
        waitUntil { repository.getActiveRemindersSync().size == 1 }
    }

    // =========================================================================
    // SECTION 11 SCENARIO 6: Contact deleted or phone changed after creation
    // =========================================================================

    @Test
    fun section11_06_deletedOrChangedContactHandledHonestlyOnFire() = runBlocking {
        val baseNow = morningAnchorMillis()
        val fakeSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(contact(30L, "Rahul Sharma", "0189928637" to "Mobile"))
        )
        ContactLookupService.contactSource = fakeSource
        val vm = createViewModel(baseNow)

        val remId = repository.addReminder(
            title = "call Rahul Sharma",
            dueTimeEpochMillis = baseNow + 3_600_000L,
            contactLookupUri = "content://com.android.contacts/contacts/lookup/k30/30",
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "0189928637"
        )

        // Contact deleted from phone
        fakeSource.contacts.clear()
        vm.triggerDueReminderPrompt(remId)
        drainMain()

        val prompt = vm.dueCallReminderPrompt.value
        assertNotNull(prompt)
        assertFalse(prompt!!.isContactAvailable)
        assertNull(prompt.phoneNumber)
        assertTrue(prompt.unavailableReason!!.contains("deleted", ignoreCase = true))
        assertNull(Shadows.shadowOf(app).nextStartedActivity)

        // Re-add contact with a DIFFERENT phone number -> changed number detection
        vm.clearDueCallPromptOnly()
        fakeSource.contacts.add(contact(30L, "Rahul Sharma", "9999888877" to "Mobile"))
        vm.triggerDueReminderPrompt(remId)
        drainMain()

        val promptChanged = vm.dueCallReminderPrompt.value!!
        assertFalse(promptChanged.isContactAvailable)
        assertTrue(promptChanged.unavailableReason!!.contains("changed", ignoreCase = true))
    }

    // =========================================================================
    // SECTION 11 SCENARIO 7, 8, 9, 10: Due notification, No auto-dial, Decline, Confirm -> ACTION_DIAL
    // =========================================================================

    @Test
    fun section11_07_08_09_10_dueNotificationNoAutoCallDeclineAndConfirmDial() = runBlocking {
        val baseNow = morningAnchorMillis()
        ContactLookupService.contactSource = FakeContactSource(
            granted = true,
            contacts = mutableListOf(contact(40L, "Rahul Sharma", "0189928637" to "Mobile"))
        )
        val vm = createViewModel(baseNow)

        val remId = repository.addReminder(
            title = "call Rahul Sharma",
            dueTimeEpochMillis = baseNow + 3_600_000L,
            contactLookupUri = "content://com.android.contacts/contacts/lookup/k40/40",
            contactDisplayName = "Rahul Sharma",
            contactPhoneNumber = "0189928637"
        )

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val receiver = ReminderReceiver()

        // 7. Firing reminder posts contact-aware notification with Call Now, Later, Dismiss
        receiver.onReceive(
            app,
            Intent(app, ReminderReceiver::class.java).apply {
                action = ProactiveManager.ACTION_TRIGGER_REMINDER
                putExtra(ProactiveManager.EXTRA_REMINDER_ID, remId)
                putExtra(ProactiveManager.EXTRA_REMINDER_TITLE, "call Rahul Sharma")
            }
        )
        waitUntil { vm.dueCallReminderPrompt.value != null }
        waitUntil { Shadows.shadowOf(nm).getNotification(remId.toInt()) != null }

        val notif = Shadows.shadowOf(nm).getNotification(remId.toInt())!!
        val title = notif.extras.getString(android.app.Notification.EXTRA_TITLE)
        val body = notif.extras.getString(android.app.Notification.EXTRA_TEXT)
        assertEquals("Time to call Rahul Sharma.", title)
        assertEquals("Would you like me to call Rahul Sharma on 0189928637?", body)
        val actionTitles = notif.actions.map { it.title.toString() }
        assertEquals(listOf("Call Now", "Later", "Dismiss"), actionTitles)

        // 8. NEVER initiates call automatically when reminder fires
        assertNull("Reminder fire must NEVER auto-dial", Shadows.shadowOf(app).nextStartedActivity)

        val prompt: DueCallReminderPrompt = vm.dueCallReminderPrompt.value!!
        assertTrue(prompt.isContactAvailable)
        assertEquals("0189928637", prompt.phoneNumber)

        // 9. User declines / defers call ("later") -> snoozes without starting any dialer Intent
        vm.sendMessage("later")
        waitUntil { vm.dueCallReminderPrompt.value == null && repository.getReminderById(remId)?.isSnoozed == true }
        assertNull("Snoozing call must not open dialer", Shadows.shadowOf(app).nextStartedActivity)

        // Re-open prompt as user would when snoozed alarm fires, then confirm Call Now
        vm.triggerDueReminderPrompt(remId)
        waitUntil { vm.dueCallReminderPrompt.value != null }

        // 10. Explicit confirmation opens device dialer via Intent.ACTION_DIAL
        vm.confirmDueCallNow()
        waitUntil { vm.dueCallReminderPrompt.value == null && repository.getReminderById(remId)?.isCompleted == true }

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull("Confirming Call Now must launch ACTION_DIAL", startedIntent)
        assertEquals(Intent.ACTION_DIAL, startedIntent.action)
        assertEquals(Uri.fromParts("tel", "0189928637", null), startedIntent.data)
    }

    // =========================================================================
    // SECTION 11 BONUS: Change or remove linked contact preserves reminder
    // =========================================================================

    @Test
    fun section11_11_editAndRemoveLinkedContactPreservesReminder() = runBlocking {
        val baseNow = morningAnchorMillis()
        val vm = createViewModel(baseNow)
        val remId = repository.addReminder(
            title = "call Rahul",
            dueTimeEpochMillis = baseNow + 3_600_000L,
            contactLookupUri = "content://com.android.contacts/contacts/lookup/k1/1",
            contactDisplayName = "Rahul",
            contactPhoneNumber = "0189928637"
        )

        vm.updateReminderContact(
            reminderId = remId,
            contactLookupUri = null,
            contactDisplayName = "Mom",
            contactPhoneNumber = "+919811112222"
        )
        waitUntil { repository.getReminderById(remId)?.contactPhoneNumber == "+919811112222" }
        assertEquals("Mom", repository.getReminderById(remId)?.contactDisplayName)

        vm.removeReminderContact(remId)
        waitUntil { repository.getReminderById(remId)?.contactPhoneNumber == null }
        val remaining = repository.getReminderById(remId)
        assertNotNull("Removing linked contact must preserve reminder", remaining)
        assertEquals("call Rahul", remaining!!.title)
    }
}
