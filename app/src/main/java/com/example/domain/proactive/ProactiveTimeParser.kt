package com.example.domain.proactive

import java.util.Calendar
import java.util.regex.Pattern

object ProactiveTimeParser {

    private val PREFIX_CLEANUP = Pattern.compile(
        """(?i)^(?:yuzin|hey yuzin|arre yuzin|yuzin yaar|yuzin suno|please|can you|could you|bhai|अरे यूज़िन|नमस्ते यूज़िन)[,\s]+"""
    )

    /**
     * Parses natural language scheduling commands across English, Hindi, and Hinglish.
     * Detects relative intervals, absolute times, daily summary requests, check-in requests,
     * and flags ambiguous dates/times so Yuzin can confirm with the user before saving.
     */
    fun parseSchedule(input: String, baseTimeMillis: Long = System.currentTimeMillis()): ProactiveScheduleRequest? {
        val raw = input.trim()
        if (raw.isBlank()) return null

        val clean = PREFIX_CLEANUP.matcher(raw).replaceFirst("").trim()
        val lower = clean.lowercase()

        // 1. Daily Summary configuration commands:
        // "Give me my daily summary at 8 AM", "daily summary at 9 am", "har subah 8 baje daily summary do", "हर सुबह 8 बजे समरी दो"
        parseDailySummaryConfig(clean, lower)?.let { return it }

        // 2. Check-in configuration commands:
        // "Check with me tomorrow about my project", "kal mere project ke baare mein check karna", "check-in tomorrow at 2 PM"
        parseCheckInRequest(clean, lower, baseTimeMillis)?.let { return it }

        // 3. Relative reminders:
        // "Remind me in 15 minutes to drink water", "15 minute baad paani peene ka reminder lagao", "in 2 hours remind me"
        parseRelativeReminder(clean, lower, baseTimeMillis)?.let { return it }

        // 4. Absolute date/time reminders:
        // "Yuzin, kal subah 8 baje mujhe yaad dilana", "Remind me to call Rahul tomorrow at 10", "Remind me to call Rahul at 5"
        parseAbsoluteReminder(clean, lower, baseTimeMillis)?.let { return it }

        return null
    }

    private fun parseDailySummaryConfig(clean: String, lower: String): ProactiveScheduleRequest? {
        val summaryTriggers = listOf("daily summary", "morning summary", "evening summary", "डेली समरी", "समरी")
        val isSummary = summaryTriggers.any { lower.contains(it) || clean.contains(it) }
        if (!isSummary) return null

        val timeMatch = Pattern.compile("""(?i)(?:at\s+|ko\s+|baje\s+|बजे\s*)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje|बजे)?""").matcher(clean)
        var hour = 8
        var minute = 0
        if (timeMatch.find()) {
            val h = timeMatch.group(1)?.toIntOrNull() ?: 8
            val m = timeMatch.group(2)?.toIntOrNull() ?: 0
            val amPm = timeMatch.group(3)?.lowercase() ?: ""
            val isPM = amPm == "pm" || lower.contains("sham") || lower.contains("evening") || clean.contains("शाम")
            hour = if (isPM && h < 12) h + 12 else if (h == 12 && amPm == "am") 0 else h
            minute = m
        }

        return ProactiveScheduleRequest(
            title = "Daily Summary",
            dueTimeEpochMillis = 0L,
            isAmbiguous = false,
            isDailySummaryConfig = true,
            summaryHour = hour,
            summaryMinute = minute
        )
    }

    private fun parseCheckInRequest(clean: String, lower: String, baseTimeMillis: Long): ProactiveScheduleRequest? {
        val checkInTriggers = listOf(
            "check with me", "check in with me", "check on me",
            "check karna", "puchna", "फॉलो अप", "पूछना"
        )
        val matchesTrigger = checkInTriggers.any { lower.contains(it) || clean.contains(it) }
        if (!matchesTrigger) return null

        // Extract topic: "about my project", "project ke baare mein"
        val topicPattern = Pattern.compile("""(?i)(?:about|ke baare mein|पर)\s+(.+)""")
        val topicMatch = topicPattern.matcher(clean)
        val topic = if (topicMatch.find()) topicMatch.group(1)?.trim().orEmpty() else "your project"

        val isTomorrow = lower.contains("tomorrow") || lower.contains("kal") || clean.contains("कल")
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseTimeMillis
            if (isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 14) // Default 2 PM check-in
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        return ProactiveScheduleRequest(
            title = "Check-in: $topic",
            dueTimeEpochMillis = cal.timeInMillis,
            isAmbiguous = false,
            isCheckInConfig = true,
            checkInHour = 14,
            checkInMinute = 0
        )
    }

    private fun parseRelativeReminder(clean: String, lower: String, baseTimeMillis: Long): ProactiveScheduleRequest? {
        // "Remind me in 15 minutes to drink water", "in 30 mins remind me to take break"
        val engRelPattern = Pattern.compile("""(?i)\b(?:remind\s+me\s+)?in\s+(\d+)\s*(minutes?|mins?|hours?|hrs?)\s*(?:to\s+(.+)|about\s+(.+))?""")
        val mEng = engRelPattern.matcher(clean)
        if (mEng.find()) {
            val amount = mEng.group(1)?.toIntOrNull() ?: 15
            val unit = mEng.group(2)?.lowercase().orEmpty()
            val action = mEng.group(3) ?: mEng.group(4) ?: "Reminder"
            val durationMillis = if (unit.startsWith("h")) amount * 3600 * 1000L else amount * 60 * 1000L
            return ProactiveScheduleRequest(
                title = action.trim(),
                dueTimeEpochMillis = baseTimeMillis + durationMillis,
                isAmbiguous = false
            )
        }

        // Hinglish/Hindi: "15 minute baad paani peene ka reminder lagao", "2 ghante baad call karne ka reminder", "10 मिनट बाद याद दिलाना"
        val hinRelPattern = Pattern.compile("""(?i)(\d+)\s*(?:minute|min|ghante|hours?|hrs?|मिनट|घंटे)\s*(?:baad|ke baad|बाद)\s*(.+)$""")
        val mHin = hinRelPattern.matcher(clean)
        if (mHin.find() && (lower.contains("baad") || clean.contains("बाद"))) {
            val amount = mHin.group(1)?.toIntOrNull() ?: 15
            val isHours = lower.contains("ghante") || lower.contains("hour") || clean.contains("घंटे")
            var title = mHin.group(2)?.trim().orEmpty()
            title = title.replace(Regex("""(?i)\s*(?:ka\s+reminder(?:\s*(?:lagao|laga\s*do|set\s*karo))?|reminder(?:\s*(?:lagao|laga\s*do|set\s*karo))?|yaad\s*dilana|याद\s*दिलाना|रिमाइंडर.*)$"""), "").trim()
            if (title.isBlank()) title = "Reminder"
            val durationMillis = if (isHours) amount * 3600 * 1000L else amount * 60 * 1000L
            return ProactiveScheduleRequest(
                title = title,
                dueTimeEpochMillis = baseTimeMillis + durationMillis,
                isAmbiguous = false
            )
        }

        return null
    }

    private fun parseAbsoluteReminder(clean: String, lower: String, baseTimeMillis: Long): ProactiveScheduleRequest? {
        val reminderTriggers = listOf(
            "remind me", "reminder", "yaad dilana", "याद दिलाना", "रिमाइंडर"
        )
        val hasTrigger = reminderTriggers.any { lower.contains(it) || clean.contains(it) }
        if (!hasTrigger) return null

        // Check if no time/date is mentioned at all -> Ambiguous!
        val hasTimeIndicators = listOf(
            "at", "tomorrow", "kal", "subah", "sham", "raat", "am", "pm", "baje",
            "कल", "सुबह", "शाम", "रात", "बजे", ":00", ":30"
        ).any { lower.contains(it) || clean.contains(it) }

        // Extract title
        var title = clean
        // Strip out reminder command words
        title = title.replace(Regex("""(?i)^(?:remind\s+me\s+to|remind\s+me\s+about|set\s+a\s+reminder\s+to|set\s+reminder\s+for)\s+"""), "")
        title = title.replace(Regex("""(?i)(?:ka\s+reminder\s+daal\s+do|ka\s+reminder\s+laga\s+do|yaad\s+dilana|याद\s+दिलाना|रिमाइंडर\s+लगाओ)"""), "")

        if (!hasTimeIndicators) {
            // Ambiguous! Prompt user for preferred time
            val cleanTitle = title.trim().ifBlank { "your task" }
            return ProactiveScheduleRequest(
                title = cleanTitle,
                dueTimeEpochMillis = baseTimeMillis + (60 * 60 * 1000L), // Fallback 1 hour
                isAmbiguous = true,
                confirmationPrompt = "When should I remind you about \"$cleanTitle\"? (e.g., In 1 hour, tomorrow at 9 AM, or 5 PM today?)"
            )
        }

        // Parse date
        val isTomorrow = lower.contains("tomorrow") || lower.contains("kal") || clean.contains("कल")
        val isEvening = lower.contains("pm") || lower.contains("sham") || lower.contains("raat") || lower.contains("dopahar") || clean.contains("शाम") || clean.contains("रात")
        val isMorning = lower.contains("am") || lower.contains("subah") || clean.contains("सुबह")

        // Parse numeric hour & minute: e.g. "at 5", "at 8:30 AM", "8 baje", "8:15"
        val timeRegex = Pattern.compile("""(?i)(?:at\s+|ko\s+|baje\s+|बजे\s*)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje|बजे)?""")
        val m = timeRegex.matcher(clean)

        var hour = -1
        var minute = 0
        var foundExplicitTime = false

        while (m.find()) {
            val num = m.group(1)?.toIntOrNull() ?: -1
            if (num in 1..24) {
                hour = num
                minute = m.group(2)?.toIntOrNull() ?: 0
                val amPm = m.group(3)?.lowercase() ?: ""
                if (amPm == "pm") hour = if (hour < 12) hour + 12 else hour
                else if (amPm == "am" && hour == 12) hour = 0
                else if (isEvening && hour < 12) hour += 12
                foundExplicitTime = true
                break
            }
        }

        if (!foundExplicitTime) {
            val cleanTitle = title.trim().ifBlank { "Reminder" }
            return ProactiveScheduleRequest(
                title = cleanTitle,
                dueTimeEpochMillis = baseTimeMillis + (60 * 60 * 1000L),
                isAmbiguous = true,
                confirmationPrompt = "What time would you like the reminder for \"$cleanTitle\"?"
            )
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = baseTimeMillis
            if (isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If time is earlier than now on the same day, bump to tomorrow
            if (!isTomorrow && timeInMillis <= baseTimeMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        // Clean title from extracted time fragments
        var finalTitle = title
            .replace(Regex("""(?i)\b(?:tomorrow|today|kal|subah|sham|raat|at|in|सुबह|शाम|रात|कल)\b"""), "")
            .replace(Regex("""\d{1,2}(?::\d{2})?\s*(?:am|pm|baje|बजे)?""", RegexOption.IGNORE_CASE), "")
            .trim()
            .trim(',', '.', ':', '-')

        if (finalTitle.isBlank()) finalTitle = "Reminder"

        // Check if ambiguous hour without AM/PM or morning/evening tag:
        // E.g. "Remind me to call Rahul at 5" -> could be 5 AM or 5 PM
        val isAmPmAmbiguous = !lower.contains("am") && !lower.contains("pm") &&
                !lower.contains("subah") && !lower.contains("sham") && !lower.contains("raat") &&
                !clean.contains("सुबह") && !clean.contains("शाम") && (hour in 1..11)

        val confirmationPrompt = if (isAmPmAmbiguous) {
            "I've scheduled this reminder for ${if (hour in 1..11) "$hour:00 PM" else "$hour:00"}. Would you like AM or PM instead?"
        } else null

        return ProactiveScheduleRequest(
            title = finalTitle,
            dueTimeEpochMillis = cal.timeInMillis,
            isAmbiguous = isAmPmAmbiguous,
            confirmationPrompt = confirmationPrompt
        )
    }
}
