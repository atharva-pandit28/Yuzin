package com.example.ui.history

import androidx.compose.runtime.Immutable
import com.example.data.model.ConversationSession
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class HistoryDateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 days"),
    PREVIOUS_30_DAYS("Previous 30 days"),
    OLDER("Older")
}

@Immutable
data class ConversationHistoryEntry(
    val session: ConversationSession,
    val displayTitle: String,
    val previewText: String?,
    val isPinned: Boolean,
    val dateLabel: String
)

@Immutable
data class ConversationHistoryGroup(
    val id: String,
    val label: String,
    val isPinnedGroup: Boolean,
    val entries: List<ConversationHistoryEntry>
)

@Immutable
data class ConversationHistoryUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val activeSessionId: String = "",
    val groups: List<ConversationHistoryGroup> = emptyList(),
    val totalSessionCount: Int = 0
)

/**
 * Pure timezone-safe conversation organizer compatible with API 24+.
 * Groups pinned conversations separately and chronological unpinned conversations into
 * Today, Yesterday, Previous 7 days, Previous 30 days, and Older without duplicating items.
 */
object ConversationHistoryOrganizer {

    const val UNTITLED_FALLBACK = "Untitled conversation"

    fun organize(
        sessions: List<ConversationSession>,
        pinnedSessionIds: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): List<ConversationHistoryGroup> {
        if (sessions.isEmpty()) return emptyList()

        val deduplicated = sessions
            .filter { !it.isDeleted && it.sessionId.isNotBlank() }
            .distinctBy { it.sessionId }
            .sortedByDescending { it.lastUpdated }

        if (deduplicated.isEmpty()) return emptyList()

        val pinnedEntries = mutableListOf<ConversationHistoryEntry>()
        val bucketed = LinkedHashMap<HistoryDateBucket, MutableList<ConversationHistoryEntry>>()
        HistoryDateBucket.entries.forEach { bucketed[it] = mutableListOf() }

        val boundaries = computeBoundaries(nowMillis, timeZone)
        val sameYearFormat = SimpleDateFormat("MMM d", locale).apply { this.timeZone = timeZone }
        val otherYearFormat = SimpleDateFormat("MMM d, yyyy", locale).apply { this.timeZone = timeZone }
        val timeFormat = SimpleDateFormat("h:mm a", locale).apply { this.timeZone = timeZone }
        val dayFormat = SimpleDateFormat("EEE", locale).apply { this.timeZone = timeZone }

        for (session in deduplicated) {
            val isPinned = session.sessionId in pinnedSessionIds
            val bucket = classifyBucket(session.lastUpdated, boundaries)
            val dateLabel = formatTimestampLabel(
                timestampMillis = session.lastUpdated,
                bucket = bucket,
                boundaries = boundaries,
                timeFormat = timeFormat,
                dayFormat = dayFormat,
                sameYearFormat = sameYearFormat,
                otherYearFormat = otherYearFormat
            )
            val entry = ConversationHistoryEntry(
                session = session,
                displayTitle = resolveDisplayTitle(session.title),
                previewText = session.summary.trim().takeIf { it.isNotEmpty() },
                isPinned = isPinned,
                dateLabel = dateLabel
            )
            if (isPinned) {
                pinnedEntries.add(entry)
            } else {
                bucketed.getValue(bucket).add(entry)
            }
        }

        val groups = mutableListOf<ConversationHistoryGroup>()
        if (pinnedEntries.isNotEmpty()) {
            groups.add(
                ConversationHistoryGroup(
                    id = "PINNED",
                    label = "Pinned",
                    isPinnedGroup = true,
                    entries = pinnedEntries
                )
            )
        }
        HistoryDateBucket.entries.forEach { bucket ->
            val items = bucketed.getValue(bucket)
            if (items.isNotEmpty()) {
                groups.add(
                    ConversationHistoryGroup(
                        id = bucket.name,
                        label = bucket.label,
                        isPinnedGroup = false,
                        entries = items
                    )
                )
            }
        }
        return groups
    }

    fun resolveDisplayTitle(rawTitle: String?): String {
        val cleaned = rawTitle?.replace("\n", " ")?.trim().orEmpty()
        return cleaned.ifEmpty { UNTITLED_FALLBACK }
    }

    fun classifyTimestamp(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): HistoryDateBucket {
        return classifyBucket(timestampMillis, computeBoundaries(nowMillis, timeZone))
    }

    private data class DateBoundaries(
        val startOfToday: Long,
        val startOfYesterday: Long,
        val startOf7DaysAgo: Long,
        val startOf30DaysAgo: Long,
        val startOfYear: Long
    )

    private fun computeBoundaries(nowMillis: Long, timeZone: TimeZone): DateBoundaries {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis

        val yesterdayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val sevenDaysCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
        val thirtyDaysCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -30) }
        val yearCal = (cal.clone() as Calendar).apply {
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
        }

        return DateBoundaries(
            startOfToday = startOfToday,
            startOfYesterday = yesterdayCal.timeInMillis,
            startOf7DaysAgo = sevenDaysCal.timeInMillis,
            startOf30DaysAgo = thirtyDaysCal.timeInMillis,
            startOfYear = yearCal.timeInMillis
        )
    }

    private fun classifyBucket(timestampMillis: Long, boundaries: DateBoundaries): HistoryDateBucket {
        return when {
            timestampMillis >= boundaries.startOfToday -> HistoryDateBucket.TODAY
            timestampMillis >= boundaries.startOfYesterday -> HistoryDateBucket.YESTERDAY
            timestampMillis >= boundaries.startOf7DaysAgo -> HistoryDateBucket.PREVIOUS_7_DAYS
            timestampMillis >= boundaries.startOf30DaysAgo -> HistoryDateBucket.PREVIOUS_30_DAYS
            else -> HistoryDateBucket.OLDER
        }
    }

    private fun formatTimestampLabel(
        timestampMillis: Long,
        bucket: HistoryDateBucket,
        boundaries: DateBoundaries,
        timeFormat: SimpleDateFormat,
        dayFormat: SimpleDateFormat,
        sameYearFormat: SimpleDateFormat,
        otherYearFormat: SimpleDateFormat
    ): String {
        val date = Date(timestampMillis)
        return when (bucket) {
            HistoryDateBucket.TODAY -> timeFormat.format(date)
            HistoryDateBucket.YESTERDAY -> "Yesterday"
            HistoryDateBucket.PREVIOUS_7_DAYS -> dayFormat.format(date)
            HistoryDateBucket.PREVIOUS_30_DAYS -> sameYearFormat.format(date)
            HistoryDateBucket.OLDER -> {
                if (timestampMillis >= boundaries.startOfYear) sameYearFormat.format(date)
                else otherYearFormat.format(date)
            }
        }
    }
}
