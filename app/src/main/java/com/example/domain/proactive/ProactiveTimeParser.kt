package com.example.domain.proactive

import java.util.Calendar
import java.util.regex.Pattern

data class ParsedDateTime(
    val epochMillis: Long,
    val hasExplicitDate: Boolean,
    val hasExplicitTime: Boolean,
    val isAmPmAmbiguous: Boolean,
    val isPastTime: Boolean,
    val recurrenceRule: String = "NONE",
    val targetDateMillis: Long? = null,
    val matchedHour24: Int = -1,
    val matchedMinute: Int = 0
)

object ProactiveTimeParser {

    private val PREFIX_CLEANUP = Pattern.compile(
        """(?i)^(?:yuzin|hey yuzin|arre yuzin|yuzin yaar|yuzin suno|please|can you|could you|bhai|अरे यूज़िन|नमस्ते यूज़िन)[,\s]+"""
    )

    private val WEEKDAY_MAP = mapOf(
        "sunday" to Calendar.SUNDAY, "sun" to Calendar.SUNDAY, "raviwar" to Calendar.SUNDAY, "रविवार" to Calendar.SUNDAY,
        "monday" to Calendar.MONDAY, "mon" to Calendar.MONDAY, "somwar" to Calendar.MONDAY, "सोमवार" to Calendar.MONDAY,
        "tuesday" to Calendar.TUESDAY, "tue" to Calendar.TUESDAY, "tues" to Calendar.TUESDAY, "mangalwar" to Calendar.TUESDAY, "मंगलवार" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY, "wed" to Calendar.WEDNESDAY, "budhwar" to Calendar.WEDNESDAY, "बुधवार" to Calendar.WEDNESDAY,
        "thursday" to Calendar.THURSDAY, "thu" to Calendar.THURSDAY, "thurs" to Calendar.THURSDAY, "guruwar" to Calendar.THURSDAY, "गुरुवार" to Calendar.THURSDAY,
        "friday" to Calendar.FRIDAY, "fri" to Calendar.FRIDAY, "shukrawar" to Calendar.FRIDAY, "शुक्रवार" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY, "sat" to Calendar.SATURDAY, "shaniwar" to Calendar.SATURDAY, "शनिवार" to Calendar.SATURDAY
    )

    /**
     * Parses natural language scheduling commands across English, Hindi, and Hinglish.
     * Detects relative intervals, absolute times, weekdays, recurrence rules, daily summaries,
     * check-in requests, past-time invalid dates, and ambiguous dates/times.
     */
    fun parseSchedule(input: String, baseTimeMillis: Long = System.currentTimeMillis()): ProactiveScheduleRequest? {
        val raw = input.trim().trimEnd('.', '?', '!')
        if (raw.isBlank()) return null

        val clean = PREFIX_CLEANUP.matcher(raw).replaceFirst("").trim()
        val lower = clean.lowercase()

        // 1. Daily Summary configuration commands
        parseDailySummaryConfig(clean, lower)?.let { return it }

        // 2. Check-in configuration commands
        parseCheckInRequest(clean, lower, baseTimeMillis)?.let { return it }

        // 3. Relative reminders ("in 15 minutes", "15 minute baad")
        parseRelativeReminder(clean, lower, baseTimeMillis)?.let { return it }

        // 4. Absolute date/time reminders across English, Hindi, Hinglish
        parseAbsoluteReminder(clean, lower, baseTimeMillis)?.let { return it }

        return null
    }

    /**
     * Parses a date/time expression inside any phrase or clarification answer
     * (e.g., "6 PM", "tomorrow at 9:30 AM", "Friday 5 PM", "kal subah 8 baje", "in 20 minutes").
     */
    fun parseDateTimeExpression(
        input: String,
        baseTimeMillis: Long = System.currentTimeMillis(),
        anchoredDateMillis: Long? = null
    ): ParsedDateTime? {
        val clean = input.trim()
        if (clean.isBlank()) return null
        val lower = clean.lowercase()

        // Check recurrence
        val recurrence = parseRecurrenceRule(clean, lower)

        // Check explicit past indicators
        val mentionsYesterday = lower.contains("yesterday") || lower.contains("beeta kal") ||
            lower.contains("pichle") || clean.contains("बीता कल") ||
            Regex("""(?i)\b\d+\s*(?:minutes?|mins?|hours?|hrs?|days?)\s+ago\b""").containsMatchIn(lower) ||
            Regex("""(?i)\b\d+\s*(?:minute|min|ghante|din)\s+pehle\b""").containsMatchIn(lower)

        if (mentionsYesterday) {
            return ParsedDateTime(
                epochMillis = baseTimeMillis - 86_400_000L,
                hasExplicitDate = true,
                hasExplicitTime = true,
                isAmPmAmbiguous = false,
                isPastTime = true,
                recurrenceRule = recurrence
            )
        }

        // Check relative duration ("in 15 minutes", "in 2 hours", "15 minute baad")
        val relEng = Pattern.compile("""(?i)\bin\s+(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\b""").matcher(clean)
        if (relEng.find()) {
            val amount = relEng.group(1)?.toIntOrNull() ?: 15
            val unit = relEng.group(2)?.lowercase().orEmpty()
            val millis = when {
                unit.startsWith("s") -> amount * 1000L
                unit.startsWith("h") -> amount * 3600_000L
                else -> amount * 60_000L
            }
            return ParsedDateTime(
                epochMillis = baseTimeMillis + millis,
                hasExplicitDate = true,
                hasExplicitTime = true,
                isAmPmAmbiguous = false,
                isPastTime = false,
                recurrenceRule = recurrence
            )
        }

        val relHin = Pattern.compile("""(?i)(\d+)\s*(?:second|sec|minute|min|ghante|hours?|hrs?|मिनट|घंटे|सेकंड)\s*(?:baad|ke baad|बाद)""").matcher(clean)
        if (relHin.find()) {
            val amount = relHin.group(1)?.toIntOrNull() ?: 15
            val isHours = lower.contains("ghante") || lower.contains("hour") || clean.contains("घंटे")
            val isSeconds = lower.contains("second") || lower.contains("sec") || clean.contains("सेकंड")
            val millis = when {
                isSeconds -> amount * 1000L
                isHours -> amount * 3600_000L
                else -> amount * 60_000L
            }
            return ParsedDateTime(
                epochMillis = baseTimeMillis + millis,
                hasExplicitDate = true,
                hasExplicitTime = true,
                isAmPmAmbiguous = false,
                isPastTime = false,
                recurrenceRule = recurrence
            )
        }

        // Determine date offset / weekday
        val isTodayExplicit = Regex("""(?i)\b(today|aaj|tonight|this\s+(?:morning|afternoon|evening))\b""").containsMatchIn(lower) || clean.contains("आज")
        val isTomorrow = Regex("""(?i)\b(tomorrow|kal)\b""").containsMatchIn(lower) || clean.contains("कल")
        val isDayAfter = Regex("""(?i)\b(day after tomorrow|parso)\b""").containsMatchIn(lower) || clean.contains("परसों")
        val isNextWeek = Regex("""(?i)\b(next\s+week|agle\s+hafte)\b""").containsMatchIn(lower) || clean.contains("अगले हफ्ते")
        val targetWeekday = extractWeekday(lower, clean)
        val hasExplicitDate = isTodayExplicit || isTomorrow || isDayAfter || isNextWeek || targetWeekday != null

        val dateCal = Calendar.getInstance().apply {
            timeInMillis = anchoredDateMillis ?: baseTimeMillis
            if (isDayAfter) {
                timeInMillis = baseTimeMillis
                add(Calendar.DAY_OF_YEAR, 2)
            } else if (isTomorrow) {
                timeInMillis = baseTimeMillis
                add(Calendar.DAY_OF_YEAR, 1)
            } else if (isNextWeek) {
                timeInMillis = baseTimeMillis
                add(Calendar.DAY_OF_YEAR, 7)
                if (targetWeekday != null) {
                    while (get(Calendar.DAY_OF_WEEK) != targetWeekday) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
            } else if (isTodayExplicit) {
                timeInMillis = baseTimeMillis
            } else if (targetWeekday != null) {
                timeInMillis = baseTimeMillis
                val currentDow = get(Calendar.DAY_OF_WEEK)
                var diff = (targetWeekday - currentDow + 7) % 7
                if (diff == 0 && lower.contains("next")) diff = 7
                add(Calendar.DAY_OF_YEAR, diff)
            }
        }

        // Determine time of day cues
        val isAfternoonOrEvening = lower.contains("pm") || lower.contains("p.m.") ||
            lower.contains("sham") || lower.contains("shaam") ||
            lower.contains("raat") || lower.contains("dopahar") ||
            lower.contains("evening") || lower.contains("night") || lower.contains("tonight") ||
            lower.contains("afternoon") ||
            clean.contains("शाम") || clean.contains("रात") || clean.contains("दोपहर")
        val isMorning = lower.contains("am") || lower.contains("a.m.") ||
            lower.contains("subah") || lower.contains("savere") || lower.contains("morning") ||
            clean.contains("सुबह")

        // Check named times ("noon", "midnight")
        var hour = -1
        var minute = 0
        var explicitMeridiemFound = lower.contains("am") || lower.contains("pm") ||
            lower.contains("a.m.") || lower.contains("p.m.") ||
            isMorning || isAfternoonOrEvening
        var hasExplicitTime = false
        var is24HourFormat = false

        val timeRegex = Pattern.compile(
            """(?i)(?:at\s+|to\s+|ko\s+|for\s+|by\s+)?(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?|baje|बजे)?"""
        )
        val m = timeRegex.matcher(clean)
        while (m.find()) {
            val h = m.group(1)?.toIntOrNull() ?: -1
            val minStr = m.group(2)
            val suffix = m.group(3)?.lowercase()?.replace(".", "") ?: ""
            val hasTimeCue = minStr != null || suffix.isNotBlank() ||
                m.group(0)?.trim()?.lowercase()?.let {
                    it.startsWith("at ") || it.startsWith("to ") || it.startsWith("ko ") || it.startsWith("for ") || it.startsWith("by ")
                } == true ||
                anchoredDateMillis != null ||
                Regex("""^\d{1,2}(:\d{2})?\s*(am|pm|baje|बजे)?$""", RegexOption.IGNORE_CASE).matches(clean)

            if (h in 0..23 && hasTimeCue) {
                val parsedMin = minStr?.toIntOrNull() ?: 0
                if (parsedMin in 0..59) {
                    hour = h
                    minute = parsedMin
                    if (suffix == "pm") {
                        if (hour < 12) hour += 12
                        explicitMeridiemFound = true
                    } else if (suffix == "am") {
                        if (hour == 12) hour = 0
                        explicitMeridiemFound = true
                    } else if (hour > 12 || hour == 0) {
                        is24HourFormat = true
                        explicitMeridiemFound = true
                    } else if (isAfternoonOrEvening && hour < 12) {
                        hour += 12
                    } else if (isMorning && hour == 12) {
                        hour = 0
                    }
                    hasExplicitTime = true
                    break
                }
            }
        }

        if (!hasExplicitTime) {
            if (lower.contains("midnight") || lower.contains("aadhi raat")) {
                hour = 0; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            } else if (lower.contains("noon")) {
                hour = 12; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            } else if (lower.contains("afternoon") || lower.contains("dopahar") || clean.contains("दोपहर")) {
                hour = 14; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            } else if (lower.contains("evening") || lower.contains("sham") || lower.contains("shaam") || clean.contains("शाम")) {
                hour = 18; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            } else if (lower.contains("tonight") || lower.contains("night") || lower.contains("raat") || clean.contains("रात")) {
                hour = 20; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            } else if (lower.contains("morning") || lower.contains("subah") || lower.contains("savere") || clean.contains("सुबह")) {
                hour = 9; minute = 0; hasExplicitTime = true; explicitMeridiemFound = true
            }
        }

        if (!hasExplicitTime && !hasExplicitDate) {
            return null
        }

        if (!hasExplicitTime) {
            // Date was given (e.g., "tomorrow" or "Friday") but NO clock time or part of day -> needs clarification
            dateCal.set(Calendar.HOUR_OF_DAY, 9)
            dateCal.set(Calendar.MINUTE, 0)
            dateCal.set(Calendar.SECOND, 0)
            dateCal.set(Calendar.MILLISECOND, 0)
            return ParsedDateTime(
                epochMillis = dateCal.timeInMillis,
                hasExplicitDate = true,
                hasExplicitTime = false,
                isAmPmAmbiguous = false,
                isPastTime = false,
                recurrenceRule = recurrence,
                targetDateMillis = dateCal.timeInMillis
            )
        }

        dateCal.set(Calendar.HOUR_OF_DAY, hour)
        dateCal.set(Calendar.MINUTE, minute)
        dateCal.set(Calendar.SECOND, 0)
        dateCal.set(Calendar.MILLISECOND, 0)

        var isPast = false
        if (dateCal.timeInMillis <= baseTimeMillis) {
            if (isTodayExplicit) {
                isPast = true
            } else if (!hasExplicitDate && anchoredDateMillis == null) {
                // If same day and no explicit "today", schedule for next valid occurrence
                if (!explicitMeridiemFound && hour in 1..11) {
                    // Check if PM today is still in the future
                    val pmCal = (dateCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, hour + 12) }
                    if (pmCal.timeInMillis > baseTimeMillis) {
                        dateCal.timeInMillis = pmCal.timeInMillis
                        hour += 12
                    } else {
                        dateCal.add(Calendar.DAY_OF_YEAR, 1)
                    }
                } else {
                    dateCal.add(Calendar.DAY_OF_YEAR, 1)
                }
            } else if (targetWeekday != null && dateCal.timeInMillis <= baseTimeMillis) {
                dateCal.add(Calendar.DAY_OF_YEAR, 7)
            } else if (anchoredDateMillis != null && dateCal.timeInMillis <= baseTimeMillis) {
                isPast = true
            }
        }

        val isAmPmAmbiguous = !explicitMeridiemFound && !is24HourFormat && (hour in 1..11 || hour in 13..23 && !isAfternoonOrEvening) &&
            !lower.contains("am") && !lower.contains("pm") &&
            !isMorning && !isAfternoonOrEvening

        return ParsedDateTime(
            epochMillis = dateCal.timeInMillis,
            hasExplicitDate = hasExplicitDate,
            hasExplicitTime = true,
            isAmPmAmbiguous = isAmPmAmbiguous,
            isPastTime = isPast,
            recurrenceRule = recurrence,
            targetDateMillis = dateCal.timeInMillis,
            matchedHour24 = dateCal.get(Calendar.HOUR_OF_DAY),
            matchedMinute = dateCal.get(Calendar.MINUTE)
        )
    }

    /**
     * Resolves a user's follow-up clarification message (e.g. "6 PM", "tomorrow at 9 AM", "subah 8 baje", "PM").
     */
    fun parseTimeClarification(
        reply: String,
        baseTimeMillis: Long = System.currentTimeMillis(),
        pendingDateMillis: Long? = null,
        pendingDueMillis: Long? = null
    ): ParsedDateTime? {
        val clean = reply.trim()
        val lower = clean.lowercase()

        // Direct AM / PM toggle reply when user was asked "Would you like AM or PM instead?"
        if (pendingDueMillis != null && (lower == "am" || lower == "a.m." || lower == "morning" || lower == "subah" ||
                lower == "pm" || lower == "p.m." || lower == "evening" || lower == "sham" || lower == "night")
        ) {
            val isPm = lower.startsWith("p") || lower == "evening" || lower == "sham" || lower == "night"
            val cal = Calendar.getInstance().apply { timeInMillis = pendingDueMillis }
            val h12 = cal.get(Calendar.HOUR_OF_DAY) % 12
            cal.set(Calendar.HOUR_OF_DAY, if (isPm) h12 + 12 else h12)
            if (cal.timeInMillis <= baseTimeMillis) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return ParsedDateTime(
                epochMillis = cal.timeInMillis,
                hasExplicitDate = true,
                hasExplicitTime = true,
                isAmPmAmbiguous = false,
                isPastTime = false,
                matchedHour24 = cal.get(Calendar.HOUR_OF_DAY),
                matchedMinute = cal.get(Calendar.MINUTE)
            )
        }

        // Bare number like "7" or "18:30" or "6 pm" or "kal 9 baje"
        return parseDateTimeExpression(clean, baseTimeMillis, anchoredDateMillis = pendingDateMillis)
    }

    fun parseRecurrenceRule(clean: String, lower: String = clean.lowercase()): String {
        val everyNDays = Regex("""(?i)\b(?:every|har)\s+(\d{1,3})\s+(?:days?|din)\b""").find(lower)
        if (everyNDays != null) {
            val n = (everyNDays.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 365)
            return if (n == 1) "DAILY" else "CUSTOM:DAYS:$n"
        }
        val everyNHours = Regex("""(?i)\b(?:every|har)\s+(\d{1,3})\s+(?:hours?|hrs?|ghante)\b""").find(lower)
        if (everyNHours != null) {
            val n = (everyNHours.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 168)
            return "CUSTOM:HOURS:$n"
        }

        if (lower.contains("weekday") || lower.contains("mon to fri") || lower.contains("monday to friday")) {
            return "WEEKDAYS"
        }

        if (lower.contains("every ") || lower.contains("har ")) {
            val dayTokens = linkedSetOf<String>()
            val tokenMap = listOf(
                Regex("""(?i)\b(?:sun|sunday|raviwar)\b""") to "SUN",
                Regex("""(?i)\b(?:mon|monday|somwar)\b""") to "MON",
                Regex("""(?i)\b(?:tue|tues|tuesday|mangalwar)\b""") to "TUE",
                Regex("""(?i)\b(?:wed|wednesday|budhwar)\b""") to "WED",
                Regex("""(?i)\b(?:thu|thurs|thursday|guruwar)\b""") to "THU",
                Regex("""(?i)\b(?:fri|friday|shukrawar)\b""") to "FRI",
                Regex("""(?i)\b(?:sat|saturday|shaniwar)\b""") to "SAT"
            )
            for ((regex, code) in tokenMap) {
                if (regex.containsMatchIn(lower)) dayTokens.add(code)
            }
            if (dayTokens.size >= 2) {
                return "CUSTOM:WEEKLY_DAYS:${dayTokens.joinToString(",")}"
            }
            if (dayTokens.size == 1) {
                return "WEEKLY"
            }
        }

        return when {
            lower.contains("monthly") || lower.contains("every month") || lower.contains("har mahine") ||
                clean.contains("हर महीने") -> "MONTHLY"
            lower.contains("every week") || lower.contains("weekly") || lower.contains("har hafte") ||
                clean.contains("हर हफ्ते") -> "WEEKLY"
            lower.contains("every day") || lower.contains("everyday") || lower.contains("daily") ||
                lower.contains("every morning") || lower.contains("every evening") ||
                lower.contains("every night") || lower.contains("every afternoon") ||
                lower.contains("har subah") || lower.contains("har sham") || lower.contains("har shaam") ||
                lower.contains("har raat") || lower.contains("har roz") || lower.contains("har din") ||
                Regex("""(?i)\broz\b""").containsMatchIn(lower) ||
                clean.contains("रोज़") || clean.contains("हर दिन") ||
                clean.contains("हर सुबह") || clean.contains("हर शाम") -> "DAILY"
            else -> "NONE"
        }
    }

    private fun extractWeekday(lower: String, clean: String): Int? {
        for ((name, dow) in WEEKDAY_MAP) {
            if (name.any { it.code > 127 }) {
                if (clean.contains(name)) return dow
            } else if (Regex("""(?i)\b${Regex.escape(name)}\b""").containsMatchIn(lower)) {
                return dow
            }
        }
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

        val topicPattern = Pattern.compile("""(?i)(?:about|ke baare mein|पर)\s+(.+)""")
        val topicMatch = topicPattern.matcher(clean)
        val topic = if (topicMatch.find()) topicMatch.group(1)?.trim().orEmpty() else "your project"

        val isTomorrow = lower.contains("tomorrow") || lower.contains("kal") || clean.contains("कल")
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseTimeMillis
            if (isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 14)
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
        // Must actually look like a reminder request (or explicitly say "remind me in ...")
        val hasReminderWord = lower.contains("remind") || lower.contains("yaad") || clean.contains("याद") || clean.contains("रिमाइंड")
        if (!hasReminderWord) return null

        val engRelPattern = Pattern.compile("""(?i)\b(?:remind\s+me\s+)?in\s+(\d+)\s*(minutes?|mins?|hours?|hrs?|seconds?|secs?)\s*(?:to\s+(.+)|about\s+(.+))?""")
        val mEng = engRelPattern.matcher(clean)
        if (mEng.find()) {
            val amount = mEng.group(1)?.toIntOrNull() ?: 15
            val unit = mEng.group(2)?.lowercase().orEmpty()
            var action = mEng.group(3) ?: mEng.group(4) ?: ""
            if (action.isBlank()) {
                // Handle "Remind me to drink water in 15 minutes"
                action = clean.replace(mEng.group(0).orEmpty(), "")
                    .replace(Regex("""(?i)^remind\s+me\s+(?:to|about)\s+"""), "")
                    .trim()
            }
            if (action.isBlank()) action = "Reminder"
            val durationMillis = when {
                unit.startsWith("s") -> amount * 1000L
                unit.startsWith("h") -> amount * 3600_000L
                else -> amount * 60_000L
            }
            return ProactiveScheduleRequest(
                title = action.trim(),
                dueTimeEpochMillis = baseTimeMillis + durationMillis,
                isAmbiguous = false,
                recurrenceRule = parseRecurrenceRule(clean, lower)
            )
        }

        val hinRelPattern = Pattern.compile("""(?i)(\d+)\s*(?:minute|min|ghante|hours?|hrs?|मिनट|घंटे)\s*(?:baad|ke baad|बाद)\s*(.+)$""")
        val mHin = hinRelPattern.matcher(clean)
        if (mHin.find() && (lower.contains("baad") || clean.contains("बाद"))) {
            val amount = mHin.group(1)?.toIntOrNull() ?: 15
            val isHours = lower.contains("ghante") || lower.contains("hour") || clean.contains("घंटे")
            var title = mHin.group(2)?.trim().orEmpty()
            title = title.replace(Regex("""(?i)\s*(?:ka\s+reminder(?:\s*(?:lagao|laga\s*do|set\s*karo))?|reminder(?:\s*(?:lagao|laga\s*do|set\s*karo))?|yaad\s*dilana|yaad\s*dila\s*dena|याद\s*दिलाना|रिमाइंडर.*)$"""), "").trim()
            if (title.isBlank()) title = "Reminder"
            val durationMillis = if (isHours) amount * 3600 * 1000L else amount * 60 * 1000L
            return ProactiveScheduleRequest(
                title = title,
                dueTimeEpochMillis = baseTimeMillis + durationMillis,
                isAmbiguous = false,
                recurrenceRule = parseRecurrenceRule(clean, lower)
            )
        }

        return null
    }

    private fun parseAbsoluteReminder(clean: String, lower: String, baseTimeMillis: Long): ProactiveScheduleRequest? {
        val reminderTriggers = listOf(
            "remind me", "remind karna", "remind kar dena", "set a reminder", "set reminder",
            "reminder", "yaad dilana", "yaad dila dena", "bata dena",
            "याद दिलाना", "याद दिला देना", "रिमाइंडर"
        )
        val hasTrigger = reminderTriggers.any { lower.contains(it) || clean.contains(it) }
        if (!hasTrigger) return null

        val recurrence = parseRecurrenceRule(clean, lower)
        val parsedDateTime = parseDateTimeExpression(clean, baseTimeMillis)

        // Extract clean title even when recurrence/time phrases appear before "to ..." or "about my ..."
        var title = clean
            .replace(Regex("""(?i)^(?:please\s+)?(?:remind\s+me|set\s+(?:a\s+)?reminder|remind)\s+"""), "")
            .replace(Regex("""(?i)\b(?:mujhe\s+)?(.+?)\s+(?:ke\s+liye\s+)?remind\s+(?:karna|kar\s+dena)\b"""), "$1")
            .replace(Regex("""(?i)(?:(?:karne\s+)?(?:ka|ki)\s+reminder\s*(?:daal\s*do|laga\s*do|lagao|set\s*karo)|yaad\s+dilana|yaad\s+dila\s+dena|remind\s+karna|remind\s+kar\s+dena|याद\s+दिलाना|याद\s+दिला\s+देना|रिमाइंडर\s*लगाओ)"""), "")

        title = stripDateTimeFragments(title)
            .replace(Regex("""(?i)^(?:about\s+my|for\s+my|to|about|for|regarding|that)\s+"""), "")
            .trim()
            .trim(',', '.', ':', '-', '?', '!', ' ')
        if (title.isBlank()) title = "Reminder"

        if (parsedDateTime == null) {
            return ProactiveScheduleRequest(
                title = title,
                dueTimeEpochMillis = baseTimeMillis + (60 * 60 * 1000L),
                isAmbiguous = true,
                confirmationPrompt = "When should I remind you about \"$title\"? (e.g., In 30 minutes, tomorrow at 9 AM, or 7 PM today?)",
                recurrenceRule = recurrence,
                ambiguityReason = "MISSING_TIME_AND_DATE"
            )
        }

        if (parsedDateTime.isPastTime) {
            return ProactiveScheduleRequest(
                title = title,
                dueTimeEpochMillis = parsedDateTime.epochMillis,
                isAmbiguous = false,
                isPastTime = true,
                recurrenceRule = recurrence
            )
        }

        if (!parsedDateTime.hasExplicitTime) {
            return ProactiveScheduleRequest(
                title = title,
                dueTimeEpochMillis = parsedDateTime.epochMillis,
                isAmbiguous = true,
                confirmationPrompt = "What time would you like the reminder for \"$title\"?",
                recurrenceRule = recurrence,
                targetDateMillis = parsedDateTime.targetDateMillis,
                ambiguityReason = "MISSING_TIME"
            )
        }

        val confirmationPrompt = if (parsedDateTime.isAmPmAmbiguous) {
            val cal = Calendar.getInstance().apply { timeInMillis = parsedDateTime.epochMillis }
            val h24 = cal.get(Calendar.HOUR_OF_DAY)
            val m = cal.get(Calendar.MINUTE)
            val minStr = m.toString().padStart(2, '0')
            val dispHour = if (h24 == 0) 12 else if (h24 > 12) h24 - 12 else h24
            val amPmStr = if (h24 >= 12) "PM" else "AM"
            "I've parsed this reminder for $dispHour:$minStr $amPmStr. Would you like AM or PM instead?"
        } else null

        return ProactiveScheduleRequest(
            title = title,
            dueTimeEpochMillis = parsedDateTime.epochMillis,
            isAmbiguous = parsedDateTime.isAmPmAmbiguous,
            confirmationPrompt = confirmationPrompt,
            recurrenceRule = recurrence,
            targetDateMillis = parsedDateTime.targetDateMillis,
            ambiguityReason = if (parsedDateTime.isAmPmAmbiguous) "AM_PM_AMBIGUOUS" else ""
        )
    }

    private fun stripDateTimeFragments(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("""(?i)\b(?:every|har)\s+\d{1,3}\s+(?:days?|hours?|hrs?|weeks?|months?|din|ghante|hafte|mahine)\b"""), "")
            .replace(Regex("""(?i)\b(?:every|har)\s+(?:(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|tues|wed|thu|thurs|fri|sat|sun|somwar|mangalwar|budhwar|guruwar|shukrawar|shaniwar|raviwar)(?:\s*(?:,|and|&)\s*)?)+\b"""), "")
            .replace(Regex("""(?i)\b(?:every|har)\s+(?:morning|evening|night|afternoon|day|week|month|weekdays?|subah|sham|shaam|raat|roz|din|hafte|mahine)\b"""), "")
            .replace(Regex("""(?i)\b(?:on|at|by|for|ko)\s+(?:today|tomorrow|yesterday|aaj|kal|parso|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun)\b"""), "")
            .replace(Regex("""(?i)\b(?:today|tomorrow|yesterday|aaj|kal|parso|tonight|subah|sham|shaam|raat|dopahar|morning|evening|night|afternoon|daily|everyday|every\s+day|weekly|monthly|every\s+month|weekdays|har\s+roz|roz|mujhe|ke\s+liye)\b"""), "")
            .replace(Regex("""(?i)\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|somwar|mangalwar|budhwar|guruwar|shukrawar|shaniwar|raviwar)\b"""), "")
            .replace(Regex("""(कल|आज|परसों|सुबह|शाम|रात|दोपहर|मुझे|के लिए|रोज़|हर दिन|हर सुबह|हर शाम|हर महीने)"""), "")
            .replace(Regex("""(?i)(?:at|by|for|ko)?\s*\b\d{1,2}(?::\d{2})?\s*(?:a\.?m\.?|p\.?m\.?|baje|बजे)\b"""), "")
            .replace(Regex("""(?i)\b(?:at|on|ko)\s+\d{1,2}(?::\d{2})?\b"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim(',', '.', ':', '-', '?', '!', ' ')
        return cleaned
    }
}
