package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionRegistry
import com.example.domain.action.ActionRequest
import com.example.domain.action.ActionStatus
import com.example.domain.action.ActionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinActionTest {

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
    fun testActionRegistryDefinitionsAndSafetyRules() {
        val defs = ActionRegistry.getDefinitions()
        assertTrue(defs.isNotEmpty())

        // Sharing text must always require user confirmation
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.SHARE_TEXT, emptyMap()))

        // Deleting tasks must require user confirmation
        assertTrue(ActionRegistry.isConfirmationRequired(ActionType.MANAGE_TASK, mapOf("operation" to "DELETE")))

        // Setting a timer does not require prior confirmation
        assertFalse(ActionRegistry.isConfirmationRequired(ActionType.SET_TIMER, mapOf("durationMinutes" to "15")))

        // Creating a note does not require prior confirmation
        assertFalse(ActionRegistry.isConfirmationRequired(ActionType.CREATE_NOTE, mapOf("content" to "test")))
    }

    @Test
    fun testParseTimerInEnglishHindiAndHinglish() {
        // English
        val req1 = ActionParser.parseCommand("Set a timer for 15 minutes")
        assertNotNull(req1)
        assertEquals(ActionType.SET_TIMER, req1!!.actionType)
        assertEquals("15", req1.parameters["durationMinutes"])

        // Short English
        val req2 = ActionParser.parseCommand("start 5 min timer")
        assertNotNull(req2)
        assertEquals("5", req2!!.parameters["durationMinutes"])

        // Hinglish
        val req3 = ActionParser.parseCommand("Yuzin, 10 minute ka timer lagao")
        assertNotNull(req3)
        assertEquals(ActionType.SET_TIMER, req3!!.actionType)
        assertEquals("10", req3.parameters["durationMinutes"])

        // Hindi
        val req4 = ActionParser.parseCommand("15 मिनट का टाइमर लगाओ")
        assertNotNull(req4)
        assertEquals(ActionType.SET_TIMER, req4!!.actionType)
        assertEquals("15", req4.parameters["durationMinutes"])
    }

    @Test
    fun testParseAlarmInEnglishHindiAndHinglish() {
        // English
        val req1 = ActionParser.parseCommand("Set an alarm for 7:30 AM")
        assertNotNull(req1)
        assertEquals(ActionType.SET_ALARM, req1!!.actionType)
        assertEquals("7", req1.parameters["hour"])
        assertEquals("30", req1.parameters["minute"])
        assertEquals("AM", req1.parameters["amPm"])

        // Hinglish
        val req2 = ActionParser.parseCommand("kal subah 6 baje ka alarm lagao")
        assertNotNull(req2)
        assertEquals(ActionType.SET_ALARM, req2!!.actionType)
        assertEquals("6", req2.parameters["hour"])

        // Hindi
        val req3 = ActionParser.parseCommand("सुबह 7 बजे का अलार्म लगाओ")
        assertNotNull(req3)
        assertEquals(ActionType.SET_ALARM, req3!!.actionType)
        assertEquals("7", req3.parameters["hour"])
    }

    @Test
    fun testParseOpenAppInEnglishHindiAndHinglish() {
        // English
        val req1 = ActionParser.parseCommand("Open Spotify")
        assertNotNull(req1)
        assertEquals(ActionType.OPEN_APP, req1!!.actionType)
        assertEquals("Spotify", req1.parameters["appName"])

        // Hinglish
        val req2 = ActionParser.parseCommand("YouTube kholo")
        assertNotNull(req2)
        assertEquals(ActionType.OPEN_APP, req2!!.actionType)
        assertTrue(req2.parameters["appName"].equals("YouTube", ignoreCase = true))

        // Hindi
        val req3 = ActionParser.parseCommand("स्पॉटिफ़ाई खोलो")
        assertNotNull(req3)
        assertEquals(ActionType.OPEN_APP, req3!!.actionType)
        assertTrue(req3.parameters["appName"]!!.contains("स्पॉटिफ़ाई"))
    }

    @Test
    fun testParseNotesInEnglishHindiAndHinglish() {
        // English
        val req1 = ActionParser.parseCommand("Save this idea in my notes: Build with Jetpack Compose")
        assertNotNull(req1)
        assertEquals(ActionType.CREATE_NOTE, req1!!.actionType)
        assertTrue(req1.parameters["content"]!!.contains("Build with Jetpack Compose"))

        // Hinglish
        val req2 = ActionParser.parseCommand("Notes mein likho buy organic milk and almonds")
        assertNotNull(req2)
        assertEquals(ActionType.CREATE_NOTE, req2!!.actionType)
        assertTrue(req2.parameters["content"]!!.contains("buy organic milk and almonds"))

        // Hindi
        val req3 = ActionParser.parseCommand("नोट्स में सेव करो: कल की मीटिंग 4 बजे")
        assertNotNull(req3)
        assertEquals(ActionType.CREATE_NOTE, req3!!.actionType)
        assertTrue(req3.parameters["content"]!!.contains("कल की मीटिंग"))
    }

    @Test
    fun testParseTasksInEnglishHindiAndHinglish() {
        // English
        val req1 = ActionParser.parseCommand("Add finish my project to my task list")
        assertNotNull(req1)
        assertEquals(ActionType.MANAGE_TASK, req1!!.actionType)
        assertEquals("ADD", req1.parameters["operation"])
        assertTrue(req1.parameters["title"]!!.contains("finish my project"))

        // Hinglish
        val req2 = ActionParser.parseCommand("Task list mein call Rahul add karo")
        assertNotNull(req2)
        assertEquals(ActionType.MANAGE_TASK, req2!!.actionType)
        assertEquals("ADD", req2.parameters["operation"])
        assertTrue(req2.parameters["title"]!!.contains("call Rahul"))

        // Delete task requires confirmation
        val req3 = ActionParser.parseCommand("Delete task call Rahul")
        assertNotNull(req3)
        assertEquals(ActionType.MANAGE_TASK, req3!!.actionType)
        assertEquals("DELETE", req3.parameters["operation"])
        assertTrue(req3.requiresConfirmation)
    }

    @Test
    fun testParseCalendarAndReminder() {
        // Calendar
        val reqCal = ActionParser.parseCommand("What do I have planned tomorrow?")
        assertNotNull(reqCal)
        assertEquals(ActionType.VIEW_CALENDAR, reqCal!!.actionType)
        assertEquals("tomorrow", reqCal.parameters["queryDate"])

        // Reminder
        val reqRem = ActionParser.parseCommand("Yuzin, remind me to call Rahul tomorrow at 10")
        assertNotNull(reqRem)
        assertEquals(ActionType.CREATE_REMINDER, reqRem!!.actionType)
        assertTrue(reqRem.parameters["title"]!!.contains("call Rahul"))
    }

    @Test
    fun testRoomNotesAndTasksPersistence() = runBlocking {
        // 1. Notes CRUD
        val noteId = repository.addNote("Architecture", "Room + M3 + Compose")
        assertTrue(noteId > 0)

        val notesList = repository.allNotes.first()
        assertEquals(1, notesList.size)
        assertEquals("Architecture", notesList.first().title)

        repository.deleteNote(noteId)
        val afterDel = repository.allNotes.first()
        assertTrue(afterDel.isEmpty())

        // 2. Tasks CRUD
        val taskId = repository.addTask("Finish Android action system")
        assertTrue(taskId > 0)

        var tasks = repository.allTasks.first()
        assertEquals(1, tasks.size)
        assertFalse(tasks.first().isCompleted)

        repository.updateTaskStatus(taskId, true)
        tasks = repository.allTasks.first()
        assertTrue(tasks.first().isCompleted)

        repository.deleteTask(taskId)
        tasks = repository.allTasks.first()
        assertTrue(tasks.isEmpty())
    }

    @Test
    fun testActionExecutionNoteAndTask() = runBlocking {
        val noteReq = ActionRequest(
            actionType = ActionType.CREATE_NOTE,
            parameters = mapOf("title" to "Meeting", "content" to "Discuss project roadmap"),
            summary = "Save Note"
        )
        val resultNote = ActionExecutor.executeAction(context, noteReq, repository)
        assertTrue(resultNote.isSuccess)
        assertTrue(resultNote.message.contains("Saved note"))

        val notes = repository.allNotes.first()
        assertEquals(1, notes.size)
        assertEquals("Meeting", notes.first().title)

        // Task Add
        val taskReq = ActionRequest(
            actionType = ActionType.MANAGE_TASK,
            parameters = mapOf("operation" to "ADD", "title" to "Prepare release notes"),
            summary = "Add Task"
        )
        val resultTask = ActionExecutor.executeAction(context, taskReq, repository)
        assertTrue(resultTask.isSuccess)

        val tasks = repository.allTasks.first()
        assertEquals(1, tasks.size)
        assertEquals("Prepare release notes", tasks.first().title)
    }

    @Test
    fun testDuplicateActionPrevention() = runBlocking {
        val req = ActionRequest(
            actionType = ActionType.CREATE_NOTE,
            parameters = mapOf("title" to "Duplicate Test", "content" to "Testing deduplication"),
            summary = "Save Note"
        )

        // First execution succeeds
        val res1 = ActionExecutor.executeAction(context, req, repository)
        assertTrue(res1.isSuccess)

        // Immediate duplicate execution within 4 seconds is rejected
        val res2 = ActionExecutor.executeAction(context, req, repository)
        assertFalse(res2.isSuccess)
        assertTrue(res2.message.contains("Duplicate action ignored"))
    }

    @Test
    fun testNonExistentAppLaunchReporting() = runBlocking {
        val fakeAppReq = ActionRequest(
            actionType = ActionType.OPEN_APP,
            parameters = mapOf("appName" to "TotallyNonExistentApp999"),
            summary = "Open App"
        )

        val result = ActionExecutor.executeAction(context, fakeAppReq, repository)
        // Must truthfully report failure rather than pretending it succeeded
        assertFalse(result.isSuccess)
        assertTrue(result.message.contains("not installed"))
    }

    @Test
    fun testCalendarPermissionRequirement() = runBlocking {
        val calReq = ActionRequest(
            actionType = ActionType.VIEW_CALENDAR,
            parameters = mapOf("queryDate" to "today"),
            summary = "View Calendar"
        )

        val result = ActionExecutor.executeAction(context, calReq, repository)
        // In Robolectric environment where READ_CALENDAR is not granted by default,
        // it must report permission required instead of crashing
        if (!result.isSuccess) {
            assertTrue(result.message.contains("permission", ignoreCase = true))
        }
    }
}
