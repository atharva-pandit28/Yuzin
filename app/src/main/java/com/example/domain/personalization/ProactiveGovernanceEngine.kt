package com.example.domain.personalization

import com.example.data.model.MemoryItem
import com.example.domain.assistant.PersonalGoal
import com.example.domain.assistant.RichTaskItem
import com.example.domain.assistant.ScheduleConflict
import com.example.domain.assistant.TaskPriority
import com.example.domain.assistant.TaskRecurrence
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Phase 46 Context-Aware Proactive Assistance & Suggestion Governance Engine.
 *
 * Strictly grounded in real authorized local data (tasks, goals, conflicts, memories).
 * Never fabricates deadlines, appointments, calendar/email/location access,
 * never executes consequential actions without confirmation, and never runs
 * continuous background AI jobs.
 */
object ProactiveGovernanceEngine {

    private const val SIX_HOURS_MS = 6L * 3600L * 1000L
    private const val DAY_MS = 24L * 3600L * 1000L

    fun isQuietHour(nowMillis: Long, prefs: ProactiveGovernancePrefs): Boolean {
        if (!prefs.quietHoursEnabled) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val start = prefs.quietStartHour.coerceIn(0, 23)
        val end = prefs.quietEndHour.coerceIn(0, 23)
        return if (start <= end) {
            hour in start until end
        } else {
            // Wrap-around window, e.g., 22:00 -> 07:00
            hour >= start || hour < end
        }
    }

    fun generateGovernedSuggestions(
        ownerId: String,
        richTasks: List<RichTaskItem>,
        goals: List<PersonalGoal>,
        conflicts: List<ScheduleConflict>,
        memories: List<MemoryItem>,
        prefs: ProactiveGovernancePrefs,
        dismissedIds: Set<String>,
        snoozedUntilById: Map<String, Long>,
        nowMillis: Long
    ): Pair<List<GovernedProactiveSuggestion>, Int> {
        val safeOwner = ownerId.trim()
        if (safeOwner.isBlank()) return emptyList<GovernedProactiveSuggestion>() to 0

        val ownerTasks = richTasks.filter { it.ownerId == safeOwner }
        val ownerGoals = goals.filter { it.ownerId == safeOwner }
        val ownerMemories = memories.filter { it.ownerId == safeOwner && !it.isDeleted }

        val quietActive = isQuietHour(nowMillis, prefs)
        val globalSuppressReason = when {
            !prefs.enabled -> "Proactive suggestions disabled by user"
            quietActive -> "Suppressed during Quiet Hours (${prefs.quietStartHour}:00–${prefs.quietEndHour}:00)"
            else -> null
        }

        val candidates = mutableListOf<GovernedProactiveSuggestion>()
        val timeFmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)

        // 1. Overdue commitments (real Room v16 tasks only)
        ownerTasks.filter { it.isOverdue }.take(3).forEach { rt ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_ov_${rt.cloudId}",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.OVERDUE_COMMITMENT,
                    title = "Overdue: ${rt.title}",
                    summary = "Past due (${rt.dueTimeEpochMillis?.let { timeFmt.format(Date(it)) } ?: "deadline passed"}). Complete or reschedule?",
                    sourceContext = "Task #${rt.id} (${rt.provenance.displayLabel})",
                    reasonForSuggestion = "Explicit task due time is earlier than current time.",
                    relevanceScore = 0.95f,
                    freshnessLabel = "Overdue",
                    priority = rt.priority,
                    actionRisk = SuggestionActionRisk.MEDIUM_STATE_CHANGE,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + DAY_MS
                )
            )
        }

        // 2. Schedule conflicts (real Phase 42 plan conflicts)
        conflicts.take(2).forEachIndexed { idx, conflict ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_conf_${conflict.overlapStartMillis}_$idx",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.SCHEDULE_CONFLICT,
                    title = "Commitment overlap detected",
                    summary = conflict.description,
                    sourceContext = "Phase 42 Daily Plan conflict check",
                    reasonForSuggestion = "Two known local commitments overlap in time.",
                    relevanceScore = 0.92f,
                    freshnessLabel = "Timely",
                    priority = TaskPriority.HIGH,
                    actionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = conflict.overlapEndMillis.coerceAtLeast(nowMillis + SIX_HOURS_MS)
                )
            )
        }

        // 3. Upcoming deadlines (within 6 hours)
        ownerTasks.filter {
            it.isActive && !it.isOverdue && it.dueTimeEpochMillis != null && it.dueTimeEpochMillis!! <= nowMillis + SIX_HOURS_MS
        }.take(2).forEach { rt ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_dl_${rt.cloudId}",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.DEADLINE,
                    title = "Upcoming deadline: ${rt.title}",
                    summary = "Due at ${timeFmt.format(Date(rt.dueTimeEpochMillis!!))}. Want a quick prep checklist?",
                    sourceContext = "Task #${rt.id}",
                    reasonForSuggestion = "Task due time is within the next 6 hours.",
                    relevanceScore = 0.88f,
                    freshnessLabel = "Due soon",
                    priority = rt.priority,
                    actionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = rt.dueTimeEpochMillis!!
                )
            )
        }

        // 4. Recurring tasks due today/active
        ownerTasks.filter { it.isActive && it.recurrence != TaskRecurrence.NONE }.take(1).forEach { rt ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_rec_${rt.cloudId}",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.RECURRING_TASK,
                    title = "Recurring (${rt.recurrence.displayLabel}): ${rt.title}",
                    summary = "Part of your recurring task schedule. Mark done or adjust?",
                    sourceContext = "Task #${rt.id} (${rt.recurrence.displayLabel})",
                    reasonForSuggestion = "Matches an active recurring task you created.",
                    relevanceScore = 0.70f,
                    freshnessLabel = "Current",
                    priority = rt.priority,
                    actionRisk = SuggestionActionRisk.MEDIUM_STATE_CHANGE,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + DAY_MS
                )
            )
        }

        // 5. Unfinished high-priority task next step
        ownerTasks.filter { it.isActive && !it.isOverdue && it.priority.rank >= TaskPriority.HIGH.rank }
            .take(1)
            .forEach { rt ->
                candidates.add(
                    GovernedProactiveSuggestion(
                        id = "sug_next_${rt.cloudId}",
                        ownerId = safeOwner,
                        category = GovernedSuggestionCategory.UNFINISHED_TASK,
                        title = "Suggested next step: ${rt.title}",
                        summary = "High-priority active task without completion yet. Want to break it into smaller steps?",
                        sourceContext = "Task #${rt.id} [${rt.priority.displayLabel}]",
                        reasonForSuggestion = "Active high-priority task may benefit from a concrete next step.",
                        relevanceScore = 0.78f,
                        freshnessLabel = "Active",
                        priority = rt.priority,
                        actionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
                        requiresConfirmation = true,
                        createdAtMillis = nowMillis,
                        expiresAtMillis = nowMillis + DAY_MS
                    )
                )
            }

        // 6. Active goal follow-up (when no tasks linked)
        ownerGoals.firstOrNull { !it.isCompleted && it.linkedTaskCloudIds.isEmpty() }?.let { g ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_goal_${g.id}",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.GOAL_FOLLOW_UP,
                    title = "Goal follow-up: ${g.title}",
                    summary = "This tracked goal has no linked tasks yet. Want to pick one small milestone?",
                    sourceContext = "Phase 42 Goal (${g.category})",
                    reasonForSuggestion = "User-created active goal has no linked action items.",
                    relevanceScore = 0.72f,
                    freshnessLabel = "Ongoing",
                    priority = TaskPriority.MEDIUM,
                    actionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + 3L * DAY_MS
                )
            )
        }

        // 7. Relevant saved note/memory reminder (confirmed project memory only)
        ownerMemories.firstOrNull { it.isConfirmed && it.category.equals("Project", ignoreCase = true) }?.let { m ->
            candidates.add(
                GovernedProactiveSuggestion(
                    id = "sug_mem_${m.id}",
                    ownerId = safeOwner,
                    category = GovernedSuggestionCategory.RELEVANT_NOTE,
                    title = "Saved project context",
                    summary = "Relevant approved note: \"${m.content.take(90)}\".",
                    sourceContext = "Phase 33 Confirmed Memory #${m.id}",
                    reasonForSuggestion = "Confirmed project memory is available for continuity.",
                    relevanceScore = 0.62f,
                    freshnessLabel = "Saved",
                    priority = TaskPriority.LOW,
                    actionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
                    requiresConfirmation = true,
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + 3L * DAY_MS
                )
            )
        }

        // Apply governance: deduplicate, drop expired, apply category filter, dismissals, snooze, quiet hours, and daily cap
        val deduped = candidates.distinctBy { it.id }
        var suppressedCount = 0
        val governed = mutableListOf<GovernedProactiveSuggestion>()

        for (sug in deduped.sortedByDescending { it.relevanceScore }) {
            if (nowMillis > sug.expiresAtMillis) {
                suppressedCount++
                continue
            }
            if (prefs.respectDismissals && sug.id in dismissedIds) {
                suppressedCount++
                governed.add(sug.copy(dismissed = true, suppressedReason = "Dismissed by user"))
                continue
            }
            val snoozeUntil = snoozedUntilById[sug.id]
            if (snoozeUntil != null && nowMillis < snoozeUntil) {
                suppressedCount++
                governed.add(sug.copy(snoozedUntilMillis = snoozeUntil, suppressedReason = "Snoozed by user"))
                continue
            }
            if (sug.category !in prefs.allowedCategories) {
                suppressedCount++
                governed.add(sug.copy(suppressedReason = "Category muted by user"))
                continue
            }
            if (globalSuppressReason != null) {
                suppressedCount++
                governed.add(sug.copy(suppressedReason = globalSuppressReason))
                continue
            }
            if (governed.count { it.suppressedReason == null } >= prefs.maxSuggestionsPerDay.coerceIn(0, 20)) {
                suppressedCount++
                governed.add(sug.copy(suppressedReason = "Daily suggestion frequency cap reached (${prefs.maxSuggestionsPerDay}/day)"))
                continue
            }
            governed.add(sug)
        }

        return governed to suppressedCount
    }

    fun convertGoalsToRecords(
        ownerId: String,
        goals: List<PersonalGoal>
    ): List<GoalHabitRecord> = goals
        .filter { it.ownerId == ownerId }
        .map { g ->
            GoalHabitRecord(
                id = g.id,
                ownerId = g.ownerId,
                kind = GoalHabitKind.GOAL,
                title = g.title,
                status = if (g.isCompleted) GoalHabitStatus.COMPLETED else GoalHabitStatus.ACTIVE,
                milestones = emptyList(),
                progressNote = if (g.linkedTaskCloudIds.isEmpty()) "No linked tasks yet" else "${g.linkedTaskCloudIds.size} linked task(s)",
                linkedTaskCount = g.linkedTaskCloudIds.size,
                targetDateMillis = g.targetDateMillis,
                updatedAtMillis = g.updatedAtMillis
            )
        }
}
