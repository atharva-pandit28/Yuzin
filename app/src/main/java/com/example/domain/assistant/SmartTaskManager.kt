package com.example.domain.assistant

import com.example.data.model.UserTask
import java.util.Calendar
import java.util.Locale

/**
 * Pure deterministic task intelligence helper responsible for:
 * - Enriching Room v16 UserTask records with owner-scoped metadata.
 * - Validation and normalization.
 * - Durable duplicate prevention.
 * - Recurring task rollover calculation.
 * - Overdue / today / upcoming classification.
 * - Conversation reference resolution ("first two tasks", "my study task", "last task").
 * - Deterministic subtask breakdown suggestions (no hidden LLM calls).
 */
object SmartTaskManager {

    const val MAX_TITLE_LENGTH = 200
    const val MAX_DESCRIPTION_LENGTH = 1000
    const val MAX_CATEGORY_LENGTH = 40
    const val DUPLICATE_WINDOW_MILLIS = 24L * 60L * 60L * 1000L

    fun normalizeTitle(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun validateTitle(raw: String): Pair<Boolean, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false to "Task title cannot be empty."
        if (trimmed.length > MAX_TITLE_LENGTH) {
            return false to "Task title is too long (max $MAX_TITLE_LENGTH characters)."
        }
        return true to null
    }

    fun sanitizeCategory(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return "General"
        return trimmed.take(MAX_CATEGORY_LENGTH)
    }

    fun sanitizeDescription(raw: String?): String {
        return raw?.trim().orEmpty().take(MAX_DESCRIPTION_LENGTH)
    }

    fun sanitizeEstimatedMinutes(minutes: Int?): Int? {
        if (minutes == null) return null
        return minutes.coerceIn(5, 1440)
    }

    fun buildIdempotencyKey(ownerId: String, title: String, dueTimeEpochMillis: Long?): String {
        val normTitle = normalizeTitle(title)
        val dayBucket = dueTimeEpochMillis?.let { startOfDayMillis(it) } ?: 0L
        return "${ownerId.trim()}|$normTitle|$dayBucket"
    }

    fun enrichTasks(
        tasks: List<UserTask>,
        metadataMap: Map<String, TaskMetadata>,
        ownerId: String,
        nowMillis: Long
    ): List<RichTaskItem> {
        val todayStart = startOfDayMillis(nowMillis)
        val todayEnd = endOfDayMillis(nowMillis)
        return tasks
            .asSequence()
            .filter { !it.isDeleted && it.ownerId == ownerId }
            .map { task ->
                val rawMeta = metadataMap[task.cloudId]?.takeIf { it.ownerId == ownerId }
                val meta = rawMeta ?: TaskMetadata(
                    cloudId = task.cloudId,
                    ownerId = ownerId,
                    priority = TaskPriority.MEDIUM,
                    status = if (task.isCompleted) TaskStatus.COMPLETED else TaskStatus.PENDING,
                    category = inferCategoryFromTitle(task.title)
                )
                val effectiveStatus = when {
                    meta.status == TaskStatus.CANCELLED -> TaskStatus.CANCELLED
                    task.isCompleted -> TaskStatus.COMPLETED
                    meta.status == TaskStatus.IN_PROGRESS -> TaskStatus.IN_PROGRESS
                    else -> TaskStatus.PENDING
                }
                val due = task.dueTimeEpochMillis
                val isTerminal = effectiveStatus.isTerminal
                val isOverdue = !isTerminal && due != null && due < nowMillis
                val isDueToday = !isTerminal && due != null && due in todayStart..todayEnd
                val isUpcoming = !isTerminal && due != null && due > todayEnd
                RichTaskItem(
                    task = task,
                    metadata = meta.copy(status = effectiveStatus),
                    isOverdue = isOverdue,
                    isDueToday = isDueToday,
                    isUpcoming = isUpcoming
                )
            }
            .sortedWith(
                compareBy<RichTaskItem>(
                    { it.status.isTerminal },
                    { !it.isOverdue },
                    { -it.priority.rank },
                    { it.dueTimeEpochMillis ?: Long.MAX_VALUE },
                    { -it.task.createdAt }
                )
            )
            .toList()
    }

    fun findDuplicateTask(
        ownerId: String,
        title: String,
        dueTimeEpochMillis: Long?,
        existingTasks: List<RichTaskItem>,
        idempotencyKey: String? = null,
        recentIdempotencyKeys: Map<String, Long> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): RichTaskItem? {
        val normCandidate = normalizeTitle(title)
        if (normCandidate.isBlank()) return null

        val keyToCheck = idempotencyKey ?: buildIdempotencyKey(ownerId, title, dueTimeEpochMillis)
        val seenAt = recentIdempotencyKeys[keyToCheck]
        if (seenAt != null && (nowMillis - seenAt) in 0L..DUPLICATE_WINDOW_MILLIS) {
            existingTasks.firstOrNull {
                it.ownerId == ownerId &&
                    it.isActive &&
                    normalizeTitle(it.title) == normCandidate
            }?.let { return it }
        }

        return existingTasks.firstOrNull { existing ->
            if (existing.ownerId != ownerId || !existing.isActive) return@firstOrNull false
            if (normalizeTitle(existing.title) != normCandidate) return@firstOrNull false
            if (dueTimeEpochMillis == null && existing.dueTimeEpochMillis == null) return@firstOrNull true
            if (dueTimeEpochMillis != null && existing.dueTimeEpochMillis != null) {
                startOfDayMillis(dueTimeEpochMillis) == startOfDayMillis(existing.dueTimeEpochMillis!!)
            } else {
                // Same exact active title without conflicting deadline day is treated as duplicate
                // unless explicitly scheduled for a different day.
                true
            }
        }
    }

    fun computeNextRecurrenceDueMillis(
        currentDueMillis: Long?,
        recurrence: TaskRecurrence,
        nowMillis: Long
    ): Long? {
        if (recurrence == TaskRecurrence.NONE) return null
        val anchor = (currentDueMillis ?: nowMillis).coerceAtLeast(nowMillis - 12L * 3600L * 1000L)
        val cal = Calendar.getInstance().apply { timeInMillis = anchor }
        when (recurrence) {
            TaskRecurrence.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
            TaskRecurrence.WEEKDAYS -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                )
            }
            TaskRecurrence.WEEKLY -> cal.add(Calendar.DAY_OF_YEAR, 7)
            TaskRecurrence.MONTHLY -> cal.add(Calendar.MONTH, 1)
            TaskRecurrence.NONE -> return null
        }
        // Guarantee next occurrence is strictly in the future relative to nowMillis
        while (cal.timeInMillis <= nowMillis) {
            when (recurrence) {
                TaskRecurrence.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                TaskRecurrence.WEEKDAYS -> {
                    do {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    } while (
                        cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                        cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                    )
                }
                TaskRecurrence.WEEKLY -> cal.add(Calendar.DAY_OF_YEAR, 7)
                TaskRecurrence.MONTHLY -> cal.add(Calendar.MONTH, 1)
                TaskRecurrence.NONE -> break
            }
        }
        return cal.timeInMillis
    }

    fun resolveTaskReferences(
        rawQuery: String,
        availableTasks: List<RichTaskItem>,
        lastReference: ConversationTaskReference
    ): List<RichTaskItem> {
        val lower = rawQuery.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return emptyList()

        val activeListOrdered = if (lastReference.lastListedTaskIds.isNotEmpty()) {
            lastReference.lastListedTaskIds.mapNotNull { id ->
                availableTasks.firstOrNull { it.id == id }
            }
        } else {
            availableTasks.filter { it.isActive }
        }

        // Multi-ordinal: "first two tasks", "first 2 tasks", "top two"
        val firstNMatch = Regex("""\b(?:first|top)\s+(two|three|four|five|2|3|4|5)\b""").find(lower)
        if (firstNMatch != null) {
            val count = wordOrDigitToInt(firstNMatch.groupValues[1]) ?: 2
            return activeListOrdered.take(count)
        }

        // Single ordinals: "first task", "second task", "third task", "last task"
        if (Regex("""\b(?:first|1st)\b""").containsMatchIn(lower)) {
            return listOfNotNull(activeListOrdered.getOrNull(0))
        }
        if (Regex("""\b(?:second|2nd)\b""").containsMatchIn(lower)) {
            return listOfNotNull(activeListOrdered.getOrNull(1))
        }
        if (Regex("""\b(?:third|3rd)\b""").containsMatchIn(lower)) {
            return listOfNotNull(activeListOrdered.getOrNull(2))
        }
        if (Regex("""\blast\b""").containsMatchIn(lower)) {
            return listOfNotNull(activeListOrdered.lastOrNull())
        }

        // Pronoun references: "that task", "this task", "it", "the previous one"
        if (lower in setOf("it", "this", "that", "this task", "that task", "the previous one", "same task")) {
            val refId = lastReference.lastReferencedTaskId ?: lastReference.lastCreatedTaskId
            if (refId != null) {
                availableTasks.firstOrNull { it.id == refId }?.let { return listOf(it) }
            }
        }

        val cleanedQuery = lower
            .replace(Regex("""\b(?:my|the|a|an|task|to-?do|tasks|item|one)\b"""), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanedQuery.isBlank()) return emptyList()

        // Prefer exact normalized match, then substring on active tasks, then token overlap, then completed tasks.
        val exactActive = availableTasks.firstOrNull {
            it.isActive && normalizeTitle(it.title) == normalizeTitle(cleanedQuery)
        }
        if (exactActive != null) return listOf(exactActive)

        val substringActive = availableTasks.filter {
            it.isActive && normalizeTitle(it.title).contains(normalizeTitle(cleanedQuery))
        }
        if (substringActive.isNotEmpty()) return listOf(substringActive.first())

        val queryTokens = normalizeTitle(cleanedQuery).split(" ").filter { it.length >= 2 }.toSet()
        if (queryTokens.isNotEmpty()) {
            val scored = availableTasks.filter { it.isActive }.mapNotNull { item ->
                val titleTokens = normalizeTitle(item.title).split(" ").filter { it.length >= 2 }.toSet()
                val overlap = queryTokens.intersect(titleTokens).size
                if (overlap > 0) item to (overlap.toDouble() / queryTokens.size.toDouble()) else null
            }.sortedByDescending { it.second }
            if (scored.isNotEmpty() && scored.first().second >= 0.5) {
                return listOf(scored.first().first)
            }
        }

        val fallbackCompleted = availableTasks.firstOrNull {
            normalizeTitle(it.title).contains(normalizeTitle(cleanedQuery))
        }
        return listOfNotNull(fallbackCompleted)
    }

    fun inferCategoryFromTitle(title: String): String {
        val lower = title.lowercase(Locale.ROOT)
        return when {
            listOf("study", "exam", "assignment", "homework", "chapter", "lecture", "notes", "read", "course", "research", "learn").any { lower.contains(it) } -> "Study"
            listOf("meeting", "report", "email", "client", "project", "slides", "presentation", "work", "deadline", "review", "sprint", "deploy").any { lower.contains(it) } -> "Work"
            listOf("gym", "workout", "run", "walk", "medicine", "doctor", "health", "water", "sleep", "dentist", "yoga").any { lower.contains(it) } -> "Health"
            listOf("buy", "grocery", "groceries", "shopping", "order", "pick up", "market", "milk", "vegetables").any { lower.contains(it) } -> "Errands"
            listOf("bill", "rent", "bank", "invoice", "pay", "tax", "budget", "expense", "emi").any { lower.contains(it) } -> "Finance"
            else -> "Personal"
        }
    }

    fun inferPriorityFromText(text: String): TaskPriority? {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            listOf("urgent", "asap", "immediately", "critical", "emergency", "p0").any { lower.contains(it) } -> TaskPriority.URGENT
            listOf("high priority", "important", "priority high", "must do", "p1").any { lower.contains(it) } -> TaskPriority.HIGH
            listOf("low priority", "whenever", "someday", "not urgent", "p3").any { lower.contains(it) } -> TaskPriority.LOW
            listOf("medium priority", "normal priority", "p2").any { lower.contains(it) } -> TaskPriority.MEDIUM
            else -> null
        }
    }

    fun inferRecurrenceFromText(text: String): TaskRecurrence {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            listOf("every weekday", "weekdays", "monday to friday", "mon-fri").any { lower.contains(it) } -> TaskRecurrence.WEEKDAYS
            listOf("every day", "daily", "each day", "roz").any { lower.contains(it) } -> TaskRecurrence.DAILY
            listOf("every week", "weekly", "once a week", "har hafte").any { lower.contains(it) } -> TaskRecurrence.WEEKLY
            listOf("every month", "monthly", "once a month", "har mahine").any { lower.contains(it) } -> TaskRecurrence.MONTHLY
            else -> TaskRecurrence.NONE
        }
    }

    /**
     * Deterministic, non-LLM subtask breakdown helper for complex/large tasks.
     */
    fun suggestSubtasks(title: String, category: String): List<String> {
        val lower = title.lowercase(Locale.ROOT)
        val clean = title.trim().ifBlank { "task" }
        return when {
            category == "Study" || lower.contains("exam") || lower.contains("assignment") || lower.contains("study") -> listOf(
                "Review syllabus & key requirements for \"$clean\"",
                "Outline notes and key concepts",
                "Complete focused study / draft block",
                "Self-check and finalize \"$clean\""
            )
            category == "Work" || lower.contains("project") || lower.contains("report") || lower.contains("presentation") -> listOf(
                "Define goal and deliverables for \"$clean\"",
                "Gather required references and inputs",
                "Draft core content",
                "Review, polish, and share \"$clean\""
            )
            else -> listOf(
                "Clarify the next concrete action for \"$clean\"",
                "Gather anything needed before starting",
                "Complete main step and verify done"
            )
        }
    }

    fun startOfDayMillis(epochMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDayMillis(epochMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    private fun wordOrDigitToInt(raw: String): Int? = when (raw.lowercase(Locale.ROOT)) {
        "two", "2" -> 2
        "three", "3" -> 3
        "four", "4" -> 4
        "five", "5" -> 5
        else -> null
    }
}
