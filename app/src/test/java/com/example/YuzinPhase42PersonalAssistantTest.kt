package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.InMemoryAssistantStorage
import com.example.data.local.PersonalAssistantStore
import com.example.data.model.ScheduledReminder
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.assistant.AssistantActionLifecycle
import com.example.domain.assistant.DailyPlanningEngine
import com.example.domain.assistant.PersonalAssistantCoordinator
import com.example.domain.assistant.PlanItemKind
import com.example.domain.assistant.ProactiveAssistantPrefs
import com.example.domain.assistant.SmartTaskManager
import com.example.domain.assistant.TaskPriority
import com.example.domain.assistant.TaskProvenance
import com.example.domain.assistant.TaskRecurrence
import com.example.domain.assistant.TaskStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase42PersonalAssistantTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository
    private lateinit var store: PersonalAssistantStore
    private lateinit var coordinator: PersonalAssistantCoordinator
    private var fixedNowMillis: Long = 0L

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        store = PersonalAssistantStore(InMemoryAssistantStorage())
        fixedNowMillis = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        coordinator = PersonalAssistantCoordinator(
            repository = repository,
            store = store,
            memoryCoordinator = null,
            clockMillisProvider = { fixedNowMillis }
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `room database remains strictly at version 16`() {
        assertEquals(16, db.openHelper.readableDatabase.version)
    }

    @Test
    fun `task CRUD validation and metadata enrichment work end to end`() = runTest {
        val bad = coordinator.createTask("   ")
        assertFalse(bad.isSuccess)
        assertEquals(AssistantActionLifecycle.FAILED, bad.lifecycle)

        val tooLong = coordinator.createTask("x".repeat(250))
        assertFalse(tooLong.isSuccess)

        val dueLaterToday = fixedNowMillis + 4 * 3600_000L
        val created = coordinator.createTask(
            title = "Prepare biology notes",
            dueTimeEpochMillis = dueLaterToday,
            priority = TaskPriority.HIGH,
            category = "Study",
            description = "Summarize chapters 3 and 4",
            estimatedMinutes = 45,
            ownerId = "local_user"
        )
        assertTrue(created.isSuccess)
        assertNotNull(created.affectedTaskId)

        val item = coordinator.richTasks.value.first { it.id == created.affectedTaskId }
        assertEquals(TaskPriority.HIGH, item.priority)
        assertEquals("Study", item.category)
        assertEquals(TaskStatus.PENDING, item.status)
        assertEquals(45, item.estimatedMinutes)
        assertTrue(item.isDueToday)
        assertFalse(item.isOverdue)

        val started = coordinator.updateTaskDetails(item.id, newStatus = TaskStatus.IN_PROGRESS)
        assertTrue(started.isSuccess)
        assertEquals(TaskStatus.IN_PROGRESS, coordinator.richTasks.value.first { it.id == item.id }.status)

        val cancelled = coordinator.updateTaskDetails(item.id, newStatus = TaskStatus.CANCELLED)
        assertTrue(cancelled.isSuccess)
        val afterCancel = coordinator.richTasks.value.first { it.id == item.id }
        assertEquals(TaskStatus.CANCELLED, afterCancel.status)
        assertFalse(afterCancel.isActive)
    }

    @Test
    fun `durable duplicate prevention blocks repeated active task creation`() = runTest {
        val first = coordinator.createTask("Buy milk and eggs", ownerId = "local_user")
        assertTrue(first.isSuccess)
        assertFalse(first.duplicatePrevented)

        val second = coordinator.createTask("buy milk and eggs!", ownerId = "local_user")
        assertTrue(second.isSuccess)
        assertTrue(second.duplicatePrevented)
        assertEquals(first.affectedTaskId, second.affectedTaskId)
        assertEquals(1, coordinator.richTasks.value.size)
        assertEquals(1, coordinator.diagnostics.value.duplicatePreventedCount)
    }

    @Test
    fun `recurring task completion creates next occurrence without duplicating`() = runTest {
        val due = fixedNowMillis + 3600_000L
        val created = coordinator.createTask(
            title = "Daily Spanish practice",
            dueTimeEpochMillis = due,
            recurrence = TaskRecurrence.DAILY,
            ownerId = "local_user"
        )
        assertTrue(created.isSuccess)
        val taskId = created.affectedTaskId!!

        val completed = coordinator.updateTaskDetails(taskId, newStatus = TaskStatus.COMPLETED)
        assertTrue(completed.isSuccess)
        assertTrue(completed.message.contains("Scheduled next daily occurrence"))

        val all = coordinator.richTasks.value
        assertEquals(2, all.size)
        assertEquals(1, all.count { it.status == TaskStatus.COMPLETED })
        assertEquals(1, all.count { it.status == TaskStatus.PENDING && it.provenance == TaskProvenance.RECURRENCE })
    }

    @Test
    fun `overdue tasks are detected and daily planner never fabricates slots without window`() = runTest {
        val yesterday = fixedNowMillis - 24 * 3600_000L
        val laterToday = fixedNowMillis + 5 * 3600_000L
        coordinator.createTask("Submit overdue lab", dueTimeEpochMillis = yesterday, priority = TaskPriority.HIGH)
        coordinator.createTask("Review thesis draft", dueTimeEpochMillis = laterToday, priority = TaskPriority.URGENT)

        val reminder = ScheduledReminder(
            id = 11L,
            title = "Advisor check-in",
            dueTimeEpochMillis = fixedNowMillis + 2 * 3600_000L,
            ownerId = "local_user"
        )
        coordinator.refreshState(
            ownerId = "local_user",
            rawRemindersOverride = listOf(reminder)
        )
        val plan = coordinator.dailyPlan.value!!
        assertFalse(plan.hasUserProvidedWindow)
        assertEquals(1, plan.actualEvents.size)
        assertEquals(PlanItemKind.ACTUAL_SCHEDULED_EVENT, plan.actualEvents.first().kind)
        assertEquals(1, plan.overdueCarryover.size)
        assertEquals("Submit overdue lab", plan.overdueCarryover.first().title)
        assertTrue(plan.suggestedSlots.all { it.startMillis == null && it.endMillis == null })
    }

    @Test
    fun `daily planner fits tasks into user window and detects overlaps`() = runTest {
        val tenAm = fixedNowMillis + 1 * 3600_000L
        val tenFifteenAm = fixedNowMillis + 75 * 60_000L
        coordinator.createTask(
            title = "Write summary",
            dueTimeEpochMillis = tenFifteenAm,
            priority = TaskPriority.HIGH,
            estimatedMinutes = 45
        )
        val reminders = listOf(
            ScheduledReminder(id = 1L, title = "Meeting A", dueTimeEpochMillis = tenAm, ownerId = "local_user"),
            ScheduledReminder(id = 2L, title = "Meeting B", dueTimeEpochMillis = tenFifteenAm, ownerId = "local_user")
        )
        coordinator.refreshState(
            ownerId = "local_user",
            rawRemindersOverride = reminders,
            availableWindowStartMillis = fixedNowMillis,
            availableWindowEndMillis = fixedNowMillis + 4 * 3600_000L
        )
        val plan = coordinator.dailyPlan.value!!
        assertTrue(plan.hasUserProvidedWindow)
        assertTrue(plan.conflicts.size >= 2)
        assertEquals(1, plan.suggestedSlots.size)
        assertEquals(fixedNowMillis, plan.suggestedSlots.first().startMillis)
        assertEquals(fixedNowMillis + 45 * 60_000L, plan.suggestedSlots.first().endMillis)
    }

    @Test
    fun `natural language commands resolve ordinals reschedule and preserve voice parity`() = runTest {
        val t1 = coordinator.createTask("Read chapter 1", priority = TaskPriority.HIGH)
        val t2 = coordinator.createTask("Study physics equations", priority = TaskPriority.HIGH)
        coordinator.createTask("Clean desk", priority = TaskPriority.LOW)
        coordinator.recordListedTasks(listOf(t1.affectedTaskId!!, t2.affectedTaskId!!), "local_user")

        val planTurn = coordinator.tryHandleNaturalTurn("Help me plan my day", "s1", "local_user")
        assertTrue(planTurn.handled)
        assertTrue(planTurn.replyText.contains("Today's Plan"))
        assertTrue(planTurn.spokenReplyText.isNotBlank())

        val moveTurn = coordinator.tryHandleNaturalTurn("Move my study task to Saturday", "s1", "local_user")
        assertTrue(moveTurn.handled)
        assertTrue(moveTurn.replyText.contains("Updated task"))

        coordinator.recordListedTasks(listOf(t1.affectedTaskId!!, t2.affectedTaskId!!), "local_user")
        val doneTurn = coordinator.tryHandleNaturalTurn("I finished the first two tasks", "s1", "local_user")
        assertTrue(doneTurn.handled)
        assertEquals(2, coordinator.richTasks.value.count { it.status == TaskStatus.COMPLETED })
    }

    @Test
    fun `delete task requires explicit confirmation and cancel preserves data`() = runTest {
        val created = coordinator.createTask("Important tax filing")
        val tid = created.affectedTaskId!!

        val req = coordinator.requestDeleteTaskWithConfirmation(listOf(tid))
        assertTrue(req.requiresConfirmation)
        assertEquals(AssistantActionLifecycle.WAITING_FOR_CONFIRMATION, req.lifecycle)
        assertEquals(1, coordinator.richTasks.value.size)

        val cancelled = coordinator.cancelPendingAssistantAction()
        assertEquals(AssistantActionLifecycle.CANCELLED, cancelled.lifecycle)
        assertEquals(1, coordinator.richTasks.value.size)
        assertNull(coordinator.pendingConfirmation.value)

        coordinator.requestDeleteTaskWithConfirmation(listOf(tid))
        val confirmed = coordinator.confirmPendingAssistantAction()
        assertTrue(confirmed.isSuccess)
        assertEquals(0, coordinator.richTasks.value.size)
    }

    @Test
    fun `account isolation keeps tasks goals and confirmations strictly separated`() = runTest {
        repository.switchActiveOwner("alice")
        val aTask = coordinator.createTask("Alice secret task", ownerId = "alice")
        assertTrue(aTask.isSuccess)
        coordinator.createGoal("Alice marathon", ownerId = "alice")
        val pendingReq = coordinator.requestDeleteTaskWithConfirmation(listOf(aTask.affectedTaskId!!), ownerId = "alice")
        assertTrue(pendingReq.requiresConfirmation)

        // Switch to Bob
        repository.switchActiveOwner("bob")
        val rejected = coordinator.confirmPendingAssistantAction(ownerId = "bob")
        assertFalse(rejected.isSuccess)
        assertEquals(AssistantActionLifecycle.CANCELLED, rejected.lifecycle)

        coordinator.refreshState(ownerId = "bob")
        assertTrue(coordinator.richTasks.value.isEmpty())
        assertTrue(coordinator.goals.value.isEmpty())
    }

    @Test
    fun `proactive defaults are opt-in and respect quiet hours and lockscreen redaction`() = runTest {
        val yesterday = fixedNowMillis - 12 * 3600_000L
        coordinator.createTask("Medical follow-up form", dueTimeEpochMillis = yesterday, priority = TaskPriority.HIGH)
        coordinator.refreshState(ownerId = "local_user", isQuietHoursActive = true, notificationsPermitted = true)

        assertFalse(coordinator.prefs.value.enabled)
        assertTrue(coordinator.prefs.value.redactOnLockScreen)
        val defaultSuggestions = coordinator.proactiveSuggestions.value
        assertTrue(defaultSuggestions.isNotEmpty())
        assertTrue(defaultSuggestions.all { it.suppressedReason != null })
        assertFalse(defaultSuggestions.first().title.contains("Medical follow-up form"))

        coordinator.updateProactivePrefs(
            ProactiveAssistantPrefs(enabled = true, respectQuietHours = true, redactOnLockScreen = true),
            ownerId = "local_user",
            isQuietHoursActive = true
        )
        assertTrue(coordinator.proactiveSuggestions.value.all {
            it.suppressedReason == "Suppressed during Quiet Hours"
        })
    }

    @Test
    fun `research and knowledge task links preserve provenance`() = runTest {
        val res = coordinator.createTaskFromVerifiedSource(
            title = "Study transformer attention paper",
            summary = "Review scaled dot-product attention notes",
            provenance = TaskProvenance.RESEARCH,
            sourceTitle = "Attention Is All You Need",
            sourceUrl = "https://arxiv.org/abs/1706.03762"
        )
        assertTrue(res.isSuccess)
        val task = coordinator.richTasks.value.first { it.id == res.affectedTaskId }
        assertEquals(TaskProvenance.RESEARCH, task.provenance)
        assertEquals("Attention Is All You Need", task.sourceTitle)
        assertEquals("https://arxiv.org/abs/1706.03762", task.sourceUrl)
    }

    @Test
    fun `action parser and executor overdue filter and duplicate prevention work`() = runTest {
        val req = ActionParser.parseCommand("Show overdue tasks", fixedNowMillis)
        assertNotNull(req)
        assertEquals(ActionType.MANAGE_TASK, req!!.actionType)
        assertEquals("OVERDUE", req.parameters["filter"])

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val addReq1 = ActionParser.parseCommand("Add task Pack charger", fixedNowMillis)!!
        val r1 = ActionExecutor.executeAction(ctx, addReq1, repository, nowMillis = fixedNowMillis)
        assertTrue(r1.isSuccess)
        val addReq2 = ActionParser.parseCommand("Add task pack charger", fixedNowMillis + 10_000L)!!
        val r2 = ActionExecutor.executeAction(ctx, addReq2, repository, nowMillis = fixedNowMillis + 10_000L)
        assertTrue(r2.isSuccess)
        assertTrue("Expected durable duplicate notice, got: ${r2.message}", r2.message.contains("already have an active task"))
        assertEquals(1, repository.getAllTasksSync().size)
    }

    @Test
    fun `subtask breakdown helper produces deterministic concrete steps`() {
        val steps = SmartTaskManager.suggestSubtasks("Physics exam", "Study")
        assertTrue(steps.size >= 3)
        assertTrue(steps.any { it.contains("Physics exam") })
    }
}
