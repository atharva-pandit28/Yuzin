package com.example.domain.assistant

import com.example.data.model.ScheduledReminder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deterministic Daily Planning Engine.
 *
 * Truthfulness guarantees:
 * - Never fabricates meetings, calendar events, or fake available time blocks.
 * - Strictly separates ACTUAL_SCHEDULED_EVENT (from real reminders/events) vs
 *   SUGGESTED_TASK_SLOT (proposals that require user choice) vs OVERDUE_CARRYOVER.
 * - Never silently moves existing events or reminders.
 * - Detects real overlapping intervals between scheduled commitments and warns clearly.
 */
object DailyPlanningEngine {

    private const val DEFAULT_EVENT_DURATION_MILLIS = 30L * 60L * 1000L
    private const val DEFAULT_TASK_ESTIMATE_MINUTES = 30
    private const val WEEK_MILLIS = 7L * 24L * 60L * 60L * 1000L

    fun buildDailyPlan(
        richTasks: List<RichTaskItem>,
        scheduledReminders: List<ScheduledReminder>,
        nowMillis: Long,
        availableWindowStartMillis: Long? = null,
        availableWindowEndMillis: Long? = null
    ): DailyPlanSummary {
        val todayStart = SmartTaskManager.startOfDayMillis(nowMillis)
        val todayEnd = SmartTaskManager.endOfDayMillis(nowMillis)
        val weekEnd = todayEnd + WEEK_MILLIS

        val activeTasks = richTasks.filter { it.isActive }
        val overdueTasks = activeTasks.filter { it.isOverdue }
        val dueTodayTasks = activeTasks.filter { it.isDueToday }
        val completedTodayCount = richTasks.count {
            it.status == TaskStatus.COMPLETED && it.task.updatedAt in todayStart..todayEnd
        }

        // Priority today: overdue first, then due today, then highest priority unscheduled/upcoming active tasks
        val priorityToday = (overdueTasks + dueTodayTasks + activeTasks.filter {
            !it.isOverdue && !it.isDueToday && (it.priority == TaskPriority.URGENT || it.priority == TaskPriority.HIGH)
        })
            .distinctBy { it.cloudId }
            .sortedWith(
                compareBy<RichTaskItem>(
                    { !it.isOverdue },
                    { -it.priority.rank },
                    { !it.isDueToday },
                    { it.dueTimeEpochMillis ?: Long.MAX_VALUE }
                )
            )

        val upcomingWeek = activeTasks
            .filter {
                val due = it.dueTimeEpochMillis
                due != null && due > todayEnd && due <= weekEnd
            }
            .sortedWith(
                compareBy<RichTaskItem>(
                    { it.dueTimeEpochMillis ?: Long.MAX_VALUE },
                    { -it.priority.rank }
                )
            )

        // ACTUAL scheduled items strictly come from real persisted reminders for today.
        val actualEvents = scheduledReminders
            .filter {
                !it.isDeleted &&
                    !it.isCompleted &&
                    it.status != "CANCELLED" &&
                    it.status != "COMPLETED" &&
                    it.dueTimeEpochMillis in todayStart..todayEnd
            }
            .sortedBy { it.dueTimeEpochMillis }
            .map { rem ->
                DailyPlanItem(
                    id = "rem_${rem.id}",
                    title = rem.title,
                    kind = PlanItemKind.ACTUAL_SCHEDULED_EVENT,
                    startMillis = rem.dueTimeEpochMillis,
                    endMillis = rem.dueTimeEpochMillis + DEFAULT_EVENT_DURATION_MILLIS,
                    estimatedMinutes = 30,
                    priority = if (rem.category.equals("PROJECT", ignoreCase = true) ||
                        rem.category.equals("HEALTH", ignoreCase = true)
                    ) {
                        TaskPriority.HIGH
                    } else {
                        TaskPriority.MEDIUM
                    },
                    dueTimeEpochMillis = rem.dueTimeEpochMillis,
                    isConfirmedByUser = true,
                    sourceReminderId = rem.id,
                    reason = "Existing scheduled reminder"
                )
            }

        // Overdue carryover proposals (never silently rescheduled)
        val overdueCarryover = overdueTasks
            .sortedWith(compareBy({ -it.priority.rank }, { it.dueTimeEpochMillis ?: Long.MAX_VALUE }))
            .map { rt ->
                DailyPlanItem(
                    id = "overdue_${rt.id}",
                    title = rt.title,
                    kind = PlanItemKind.OVERDUE_CARRYOVER,
                    estimatedMinutes = rt.estimatedMinutes ?: DEFAULT_TASK_ESTIMATE_MINUTES,
                    priority = rt.priority,
                    dueTimeEpochMillis = rt.dueTimeEpochMillis,
                    isConfirmedByUser = false,
                    sourceTaskId = rt.id,
                    reason = "Overdue — review, reschedule, or complete"
                )
            }

        val honestNotes = mutableListOf<String>()
        val hasValidWindow = availableWindowStartMillis != null &&
            availableWindowEndMillis != null &&
            availableWindowEndMillis > availableWindowStartMillis

        // Detect conflicts strictly among real scheduled events & fixed-time tasks due today.
        val conflicts = detectConflicts(actualEvents, dueTodayTasks)

        // Build suggested task slots WITHOUT fabricating meeting times or fake free time.
        val suggestedSlots = if (hasValidWindow) {
            honestNotes.add("Suggested blocks are placed only inside your supplied availability window.")
            fitTasksIntoUserWindow(
                tasks = priorityToday.filter { !it.isOverdue }.ifEmpty { activeTasks },
                actualEvents = actualEvents,
                windowStartMillis = availableWindowStartMillis!!,
                windowEndMillis = availableWindowEndMillis!!,
                honestNotes = honestNotes
            )
        } else {
            honestNotes.add("No availability window or external calendar connected; showing priority order without fabricated time slots.")
            priorityToday
                .filter { !it.isOverdue }
                .take(8)
                .map { rt ->
                    DailyPlanItem(
                        id = "sug_${rt.id}",
                        title = rt.title,
                        kind = PlanItemKind.SUGGESTED_TASK_SLOT,
                        startMillis = null,
                        endMillis = null,
                        estimatedMinutes = rt.estimatedMinutes ?: DEFAULT_TASK_ESTIMATE_MINUTES,
                        priority = rt.priority,
                        dueTimeEpochMillis = rt.dueTimeEpochMillis,
                        isConfirmedByUser = false,
                        sourceTaskId = rt.id,
                        reason = when {
                            rt.isDueToday -> "Due today (${rt.priority.displayLabel} priority)"
                            rt.priority == TaskPriority.URGENT -> "Urgent priority"
                            rt.priority == TaskPriority.HIGH -> "High priority"
                            else -> "Suggested focus task"
                        }
                    )
                }
        }

        if (overdueCarryover.isNotEmpty()) {
            honestNotes.add("${overdueCarryover.size} overdue task(s) need your decision before moving them.")
        }
        if (conflicts.isNotEmpty()) {
            honestNotes.add("${conflicts.size} potential schedule overlap(s) detected.")
        }

        val combinedItems = actualEvents + overdueCarryover + suggestedSlots

        return DailyPlanSummary(
            dateMillis = todayStart,
            items = combinedItems,
            actualEvents = actualEvents,
            suggestedSlots = suggestedSlots,
            overdueCarryover = overdueCarryover,
            priorityToday = priorityToday,
            upcomingWeek = upcomingWeek,
            conflicts = conflicts,
            hasUserProvidedWindow = hasValidWindow,
            honestNotes = honestNotes,
            completedTodayCount = completedTodayCount,
            totalPendingCount = activeTasks.size,
            generatedAtMillis = nowMillis
        )
    }

    fun detectConflicts(
        actualEvents: List<DailyPlanItem>,
        dueTodayTasks: List<RichTaskItem>
    ): List<ScheduleConflict> {
        val conflicts = mutableListOf<ScheduleConflict>()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

        // 1. Overlapping actual scheduled reminders/events
        for (i in actualEvents.indices) {
            for (j in i + 1 until actualEvents.size) {
                val a = actualEvents[i]
                val b = actualEvents[j]
                val aStart = a.startMillis ?: continue
                val aEnd = a.endMillis ?: continue
                val bStart = b.startMillis ?: continue
                val bEnd = b.endMillis ?: continue
                val overlapStart = maxOf(aStart, bStart)
                val overlapEnd = minOf(aEnd, bEnd)
                if (overlapStart < overlapEnd) {
                    conflicts.add(
                        ScheduleConflict(
                            firstTitle = a.title,
                            secondTitle = b.title,
                            overlapStartMillis = overlapStart,
                            overlapEndMillis = overlapEnd,
                            severity = "WARNING",
                            description = "\"${a.title}\" overlaps with \"${b.title}\" around ${timeFmt.format(Date(overlapStart))}."
                        )
                    )
                }
            }
        }

        // 2. Fixed-time task deadline falling directly inside an actual scheduled event window
        for (event in actualEvents) {
            val eStart = event.startMillis ?: continue
            val eEnd = event.endMillis ?: continue
            for (task in dueTodayTasks) {
                val due = task.dueTimeEpochMillis ?: continue
                if (due in eStart until eEnd) {
                    conflicts.add(
                        ScheduleConflict(
                            firstTitle = event.title,
                            secondTitle = task.title,
                            overlapStartMillis = due,
                            overlapEndMillis = eEnd,
                            severity = "INFO",
                            description = "Task \"${task.title}\" is due at ${timeFmt.format(Date(due))}, during reminder \"${event.title}\"."
                        )
                    )
                }
            }
        }
        return conflicts
    }

    private fun fitTasksIntoUserWindow(
        tasks: List<RichTaskItem>,
        actualEvents: List<DailyPlanItem>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        honestNotes: MutableList<String>
    ): List<DailyPlanItem> {
        // Compute genuine free intervals by subtracting actualEvents from the user's window.
        val busyIntervals = actualEvents.mapNotNull {
            val s = it.startMillis ?: return@mapNotNull null
            val e = it.endMillis ?: return@mapNotNull null
            if (e <= windowStartMillis || s >= windowEndMillis) null
            else maxOf(s, windowStartMillis) to minOf(e, windowEndMillis)
        }.sortedBy { it.first }

        val freeGaps = mutableListOf<Pair<Long, Long>>()
        var cursor = windowStartMillis
        for ((busyStart, busyEnd) in busyIntervals) {
            if (busyStart > cursor) {
                freeGaps.add(cursor to busyStart)
            }
            if (busyEnd > cursor) {
                cursor = busyEnd
            }
        }
        if (cursor < windowEndMillis) {
            freeGaps.add(cursor to windowEndMillis)
        }

        val slots = mutableListOf<DailyPlanItem>()
        val remainingTasks = tasks.toMutableList()
        var gapIndex = 0
        var gapCursor = freeGaps.firstOrNull()?.first ?: windowEndMillis

        while (remainingTasks.isNotEmpty() && gapIndex < freeGaps.size) {
            val gapEnd = freeGaps[gapIndex].second
            val task = remainingTasks.first()
            val estMinutes = task.estimatedMinutes ?: DEFAULT_TASK_ESTIMATE_MINUTES
            val neededMillis = estMinutes * 60L * 1000L

            if (gapCursor + neededMillis <= gapEnd) {
                slots.add(
                    DailyPlanItem(
                        id = "sug_${task.id}",
                        title = task.title,
                        kind = PlanItemKind.SUGGESTED_TASK_SLOT,
                        startMillis = gapCursor,
                        endMillis = gapCursor + neededMillis,
                        estimatedMinutes = estMinutes,
                        priority = task.priority,
                        dueTimeEpochMillis = task.dueTimeEpochMillis,
                        isConfirmedByUser = false,
                        sourceTaskId = task.id,
                        reason = "Suggested slot in your provided window (${estMinutes}m)"
                    )
                )
                gapCursor += neededMillis
                remainingTasks.removeAt(0)
            } else {
                gapIndex++
                gapCursor = freeGaps.getOrNull(gapIndex)?.first ?: windowEndMillis
            }
        }

        if (remainingTasks.isNotEmpty()) {
            honestNotes.add("${remainingTasks.size} task(s) did not fit inside your supplied availability window.")
        }
        return slots
    }

    fun formatReadablePlanSummary(plan: DailyPlanSummary): String {
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val sb = StringBuilder()
        sb.append("Today's Plan (${plan.totalPendingCount} active tasks")
        if (plan.completedTodayCount > 0) sb.append(", ${plan.completedTodayCount} completed today")
        sb.append("):")

        if (plan.overdueCarryover.isNotEmpty()) {
            sb.append("\nOverdue (${plan.overdueCarryover.size}):")
            plan.overdueCarryover.take(5).forEach {
                sb.append("\n• ${it.title} [${it.priority.displayLabel}]")
            }
        }

        if (plan.actualEvents.isNotEmpty()) {
            sb.append("\nScheduled Reminders (${plan.actualEvents.size}):")
            plan.actualEvents.take(5).forEach {
                val timeStr = it.startMillis?.let { s -> timeFmt.format(Date(s)) } ?: "Scheduled"
                sb.append("\n• $timeStr — ${it.title}")
            }
        }

        if (plan.suggestedSlots.isNotEmpty()) {
            val heading = if (plan.hasUserProvidedWindow) "Suggested Time Blocks" else "Suggested Focus Priorities"
            sb.append("\n$heading (${plan.suggestedSlots.size}):")
            plan.suggestedSlots.take(5).forEach {
                val prefix = if (it.startMillis != null && it.endMillis != null) {
                    "${timeFmt.format(Date(it.startMillis))}–${timeFmt.format(Date(it.endMillis))} — "
                } else ""
                sb.append("\n• $prefix${it.title} [${it.priority.displayLabel}]")
            }
        }

        if (plan.overdueCarryover.isEmpty() && plan.actualEvents.isEmpty() && plan.suggestedSlots.isEmpty()) {
            sb.append("\nYour schedule and task list look clear right now.")
        }

        if (plan.conflicts.isNotEmpty()) {
            sb.append("\nConflicts (${plan.conflicts.size}):")
            plan.conflicts.take(3).forEach { sb.append("\n• ${it.description}") }
        }

        if (!plan.hasUserProvidedWindow && plan.suggestedSlots.isNotEmpty()) {
            sb.append("\n(Share your free time window if you'd like specific suggested time slots.)")
        }
        return sb.toString()
    }
}
