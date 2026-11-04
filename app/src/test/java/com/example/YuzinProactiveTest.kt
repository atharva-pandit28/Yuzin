package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ProactiveTimeParser
import com.example.domain.proactive.ReminderReceiver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinProactiveTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun testReminderCreationEditingCompletionAndDeletion() = runBlocking {
        val now = System.currentTimeMillis()
        val dueTime = now + 3600000L

        // 1. Create reminder
        val id = repository.addReminder(
            title = "Dentist appointment",
            dueTimeEpochMillis = dueTime,
            description = "Bring medical records"
        )
        assertTrue(id > 0)

        var reminders = repository.allReminders.first()
        assertEquals(1, reminders.size)
        assertEquals("Dentist appointment", reminders.first().title)
        assertFalse(reminders.first().isCompleted)

        // 2. Edit reminder
        val existing = repository.getReminderById(id)
        assertNotNull(existing)
        repository.updateReminder(existing!!.copy(title = "Dr. Sharma Dentist"))
        val updated = repository.getReminderById(id)
        assertEquals("Dr. Sharma Dentist", updated?.title)

        // 3. Mark complete
        repository.markReminderCompleted(id)
        val completed = repository.getReminderById(id)
        assertTrue(completed!!.isCompleted)
        assertEquals("COMPLETED", completed.status)

        // 4. Delete reminder
        repository.deleteReminder(id)
        reminders = repository.allReminders.first()
        assertTrue(reminders.isEmpty())
    }

    @Test
    fun testTimeInterpretationInEnglishHindiAndHinglish() {
        val baseTime = 1700000000000L // Fixed reference epoch

        // 1. English absolute time
        val req1 = ProactiveTimeParser.parseSchedule("Remind me to call Rahul tomorrow at 10 AM", baseTime)
        assertNotNull(req1)
        assertTrue(req1!!.title.contains("call Rahul", ignoreCase = true))
        assertFalse(req1.isAmbiguous)

        // 2. Hinglish relative time: "15 minute baad paani peene ka reminder lagao"
        val req2 = ProactiveTimeParser.parseSchedule("15 minute baad paani peene ka reminder lagao", baseTime)
        assertNotNull(req2)
        assertEquals(baseTime + (15 * 60 * 1000L), req2!!.dueTimeEpochMillis)
        assertTrue(req2.title.contains("paani peene", ignoreCase = true))

        // 3. Hindi: "कल सुबह 8 बजे याद दिलाना"
        val req3 = ProactiveTimeParser.parseSchedule("कल सुबह 8 बजे याद दिलाना", baseTime)
        assertNotNull(req3)
        assertFalse(req3!!.isAmbiguous)

        // 4. English relative time: "Remind me in 30 minutes to stretch"
        val req4 = ProactiveTimeParser.parseSchedule("Remind me in 30 minutes to stretch", baseTime)
        assertNotNull(req4)
        assertEquals(baseTime + (30 * 60 * 1000L), req4!!.dueTimeEpochMillis)
        assertEquals("stretch", req4.title)
    }

    @Test
    fun testAmbiguityDetectionAndConfirmationPrompt() {
        // "Remind me to call Rahul" (Missing time/date)
        val reqAmbiguous = ProactiveTimeParser.parseSchedule("Remind me to call Rahul")
        assertNotNull(reqAmbiguous)
        assertTrue(reqAmbiguous!!.isAmbiguous)
        assertNotNull(reqAmbiguous.confirmationPrompt)
        assertTrue(reqAmbiguous.confirmationPrompt!!.contains("When should I remind you"))

        // Through ActionParser: should mark requiresConfirmation = true
        val actionReq = ActionParser.parseCommand("Remind me to call Rahul")
        assertNotNull(actionReq)
        assertEquals(ActionType.CREATE_REMINDER, actionReq!!.actionType)
        assertTrue(actionReq.requiresConfirmation)
    }

    @Test
    fun testSnoozeAndDuplicatePrevention() = runBlocking {
        val now = System.currentTimeMillis()
        val dueTime = now + 600000L

        // Duplicate prevention in repository: same title and same due time within 60s
        val id1 = repository.addReminder("Team Sync", dueTime)
        val id2 = repository.addReminder("Team Sync", dueTime + 1000L) // only 1 sec difference
        assertEquals(id1, id2) // Should return the existing ID!

        // Snooze
        repository.snoozeReminder(id1, snoozeMinutes = 15)
        val snoozed = repository.getReminderById(id1)
        assertNotNull(snoozed)
        assertTrue(snoozed!!.isSnoozed)
        assertEquals(1, snoozed.snoozeCount)
        assertNotNull(snoozed.snoozeUntilEpochMillis)
        assertTrue(snoozed.snoozeUntilEpochMillis!! > now)
    }

    @Test
    fun testQuietHoursCalculationDaytimeAndOvernight() {
        // Daytime quiet hours: 13:00 to 15:00 (1:00 PM to 3:00 PM)
        assertTrue(ProactiveManager.isWithinQuietHours(14, 0, 13, 0, 15, 0, true))
        assertFalse(ProactiveManager.isWithinQuietHours(12, 59, 13, 0, 15, 0, true))
        assertFalse(ProactiveManager.isWithinQuietHours(15, 1, 13, 0, 15, 0, true))

        // Overnight quiet hours: 22:00 to 07:00 (10:00 PM to 7:00 AM)
        assertTrue(ProactiveManager.isWithinQuietHours(23, 30, 22, 0, 7, 0, true)) // 11:30 PM -> Quiet
        assertTrue(ProactiveManager.isWithinQuietHours(3, 0, 22, 0, 7, 0, true))   // 3:00 AM -> Quiet
        assertTrue(ProactiveManager.isWithinQuietHours(6, 59, 22, 0, 7, 0, true))  // 6:59 AM -> Quiet
        assertFalse(ProactiveManager.isWithinQuietHours(7, 1, 22, 0, 7, 0, true))  // 7:01 AM -> Active
        assertFalse(ProactiveManager.isWithinQuietHours(14, 0, 22, 0, 7, 0, true)) // 2:00 PM -> Active

        // Disabled quiet hours: should always return false
        assertFalse(ProactiveManager.isWithinQuietHours(23, 30, 22, 0, 7, 0, false))
    }

    @Test
    fun testUserOptOutAndGlobalPause() {
        val profile = UserProfile(
            proactiveEnabled = true,
            globalNotificationsPaused = true
        )

        // When notifications are globally paused, delivery must be denied
        val canDeliver = ProactiveManager.canDeliverProactiveNotification(context, profile, isUrgent = false)
        assertFalse(canDeliver)

        // When notifications unpaused but inside quiet hours
        val profileQuiet = UserProfile(
            proactiveEnabled = true,
            globalNotificationsPaused = false,
            quietHoursEnabled = true,
            quietHoursStartHour = 0,
            quietHoursEndHour = 23,
            quietHoursStartMinute = 0,
            quietHoursEndMinute = 59,
            allowUrgentDuringQuietHours = false
        )
        val canDeliverQuiet = ProactiveManager.canDeliverProactiveNotification(context, profileQuiet, isUrgent = false)
        assertFalse(canDeliverQuiet)
    }

    @Test
    fun testRebootAndSchedulingPersistence() = runBlocking {
        val future = System.currentTimeMillis() + 1000000L
        repository.addReminder("Meeting after reboot", future)

        val active = repository.getActiveRemindersSync()
        assertEquals(1, active.size)
        assertEquals("Meeting after reboot", active.first().title)

        // Execute rescheduleAllActiveReminders to simulate phone reboot completion
        ProactiveManager.rescheduleAllActiveReminders(context, repository)
        assertTrue(active.first().dueTimeEpochMillis > System.currentTimeMillis())
    }

    @Test
    fun testTimezoneChangeRecalculation() = runBlocking {
        val future = System.currentTimeMillis() + 5000000L
        repository.addReminder("Flight Departure", future)

        // BroadcastReceiver handling TIMEZONE_CHANGED
        val receiver = ReminderReceiver()
        val intent = Intent(Intent.ACTION_TIMEZONE_CHANGED)
        receiver.onReceive(context, intent)

        val reminders = repository.allReminders.first()
        assertEquals(1, reminders.size)
        assertEquals("Flight Departure", reminders.first().title)
    }

    @Test
    fun testDailySummaryGeneration() = runBlocking {
        // Add one active task
        repository.addTask("Complete Kotlin tests")

        // Add one reminder for today
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 18)
        repository.addReminder("Gym session", cal.timeInMillis)

        val summary = ProactiveManager.buildDailySummary(context, repository)
        assertNotNull(summary)
        assertTrue(summary.tasks.isNotEmpty())
        assertTrue(summary.reminders.isNotEmpty())
        assertTrue(summary.summaryBody.contains("Gym session"))
        assertTrue(summary.summaryBody.contains("Complete Kotlin tests"))
    }

    @Test
    fun testGroundedProactiveCheckIn() = runBlocking {
        repository.addTask("Prepare client demo")

        val checkIn = ProactiveManager.generateProactiveCheckIn(repository)
        assertNotNull(checkIn)
        assertEquals("Task Progress Check", checkIn.title)
        assertTrue(checkIn.question.contains("Prepare client demo"))
        // Check-in must be grounded in user task, never fake personal concern
        assertEquals("Prepare client demo", checkIn.relatedTaskTitle)
    }
}
