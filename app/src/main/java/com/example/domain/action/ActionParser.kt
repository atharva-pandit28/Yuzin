package com.example.domain.action

import com.example.domain.proactive.ProactiveTimeParser
import java.util.regex.Pattern

object ActionParser {

    private val PREFIX_CLEANUP = Pattern.compile(
        """(?i)^(?:yuzin|hey yuzin|arre yuzin|yuzin yaar|yuzin suno|please|can you|could you|bhai|अरे यूज़िन|नमस्ते यूज़िन)[,\s]+"""
    )

    /**
     * Parses a natural language user command (English, Hindi, or Hinglish)
     * and returns an ActionRequest if an executable action intent is identified.
     */
    @JvmOverloads
    fun parseCommand(input: String, baseTimeMillis: Long = System.currentTimeMillis()): ActionRequest? {
        val raw = input.trim()
        if (raw.isBlank()) return null

        val clean = PREFIX_CLEANUP.matcher(raw).replaceFirst("").trim().trimEnd('.', '?', '!')
        val lower = clean.lowercase()

        // 1. MANAGE TIMER (Check remaining / Cancel) before SET_TIMER
        parseManageTimer(clean, lower)?.let { return it }

        // 2. SET TIMER
        parseTimer(clean, lower)?.let { return it }

        // 3. SET ALARM
        parseAlarm(clean, lower)?.let { return it }

        // 4. MANAGE REMINDER (List, Edit/Move, Snooze, Complete, Cancel) before CREATE_REMINDER
        parseManageReminder(clean, lower, baseTimeMillis)?.let { return it }

        // 5. CREATE REMINDER
        parseReminder(clean, lower, baseTimeMillis)?.let { return it }

        // 6. MANAGE NOTE (List, Search, Edit, Delete) before CREATE_NOTE
        parseManageNote(clean, lower)?.let { return it }

        // 7. CREATE NOTE
        parseCreateNote(clean, lower)?.let { return it }

        // 8. MANAGE TO-DO / TASK (List, Add, Complete, Update Deadline, Delete)
        parseTask(clean, lower, baseTimeMillis)?.let { return it }

        // 9. OPEN URL (before OPEN_APP)
        parseOpenUrl(clean, lower)?.let { return it }

        // 10. OPEN APP
        parseOpenApp(clean, lower)?.let { return it }

        // 11. WEB SEARCH
        parseWebSearch(clean, lower)?.let { return it }

        // 12. SHARE TEXT
        parseShareText(clean, lower)?.let { return it }

        // 13. VIEW CALENDAR
        parseViewCalendar(clean, lower)?.let { return it }

        return null
    }

    private fun parseManageTimer(clean: String, lower: String): ActionRequest? {
        val mentionsTimer = lower.contains("timer") || clean.contains("टाइमर")
        if (!mentionsTimer) return null

        // Check remaining time
        val checkTriggers = listOf(
            "how much time", "time left", "remaining", "status", "check", "kitna time", "kitna bacha",
            "कितना समय", "कितना टाइम", "दिखाओ", "बताओ"
        )
        if (checkTriggers.any { lower.contains(it) || clean.contains(it) }) {
            return ActionRequest(
                actionType = ActionType.MANAGE_TIMER,
                parameters = mapOf("operation" to "CHECK"),
                summary = "Check active timer remaining time",
                requiresConfirmation = false
            )
        }

        // Cancel / stop timer
        val cancelTriggers = listOf(
            "cancel", "stop", "delete", "remove", "clear", "end", "band karo", "rok", "hatao",
            "बंद करो", "रद्द करो", "रोको", "हटाओ"
        )
        if (cancelTriggers.any { lower.contains(it) || clean.contains(it) }) {
            val labelMatch = Pattern.compile("""(?i)(?:cancel|stop|delete|remove|clear|end)\s+(?:(?:my|the)\s+)?(.+?)\s+timer\b""").matcher(clean)
            val rawLabel = if (labelMatch.find()) labelMatch.group(1)?.trim().orEmpty() else ""
            val cleanedLabel = rawLabel.replace(Regex("""(?i)^(?:my|the|a|an|this|that|active|current)\s*"""), "").trim()
            val label = if (cleanedLabel.lowercase() in setOf("my", "the", "a", "an", "this", "that", "active", "current")) "" else cleanedLabel
            return ActionRequest(
                actionType = ActionType.MANAGE_TIMER,
                parameters = mapOf(
                    "operation" to "CANCEL",
                    "label" to label
                ),
                summary = if (label.isNotBlank()) "Cancel \"$label\" timer" else "Cancel active timer",
                requiresConfirmation = false
            )
        }

        return null
    }

    private fun parseTimer(clean: String, lower: String): ActionRequest? {
        val mentionsTimer = lower.contains("timer") || clean.contains("टाइमर")
        if (!mentionsTimer) return null

        // Optional label: "for pasta", "for tea", "labeled study"
        val labelRegex = Pattern.compile("""(?i)\b(?:for|labeled|called)\s+(?!\d)(.+)$""")
        val labelMatch = labelRegex.matcher(clean)
        val extractedLabel = if (labelMatch.find()) {
            labelMatch.group(1)?.trim()?.takeIf {
                it.isNotBlank() && !it.matches(Regex("""(?i)\d+.*"""))
            } ?: "Yuzin Timer"
        } else "Yuzin Timer"

        // English: "Set a timer for 15 minutes", "Start a 15-minute timer", "start 5 min timer", "2 min 30 sec timer"
        val patternCombo = Pattern.compile(
            """(?i)(\d+)\s*(?:minutes?|mins?|मिनट)\s*(?:and\s+)?(\d+)\s*(?:seconds?|secs?|सेकंड)\s*(?:ka\s+)?(?:timer|टाइमर)?"""
        ).matcher(clean)
        if (patternCombo.find()) {
            val mins = patternCombo.group(1)?.toIntOrNull() ?: 0
            val secs = patternCombo.group(2)?.toIntOrNull() ?: 0
            val totalSeconds = (mins * 60) + secs
            if (totalSeconds > 0) {
                return ActionRequest(
                    actionType = ActionType.SET_TIMER,
                    parameters = mapOf(
                        "durationMinutes" to maxOf(1, totalSeconds / 60).toString(),
                        "durationSeconds" to totalSeconds.toString(),
                        "label" to extractedLabel
                    ),
                    summary = "Start timer for ${mins}m ${secs}s",
                    requiresConfirmation = false
                )
            }
        }

        val patternEnglish = Pattern.compile(
            """(?i)\b(?:set|start|create)\s+(?:an?\s+)?(?:timer\s+(?:for\s+)?(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?)|(\d+)[-\s]*(hours?|hrs?|minute|min|second|sec)\s+timer)\b"""
        )
        val mEng = patternEnglish.matcher(clean)
        if (mEng.find()) {
            val amountStr = mEng.group(1) ?: mEng.group(3)
            val unitStr = (mEng.group(2) ?: mEng.group(4) ?: "min").lowercase()
            val amount = amountStr?.toIntOrNull() ?: 5
            val durationSeconds = when {
                unitStr.startsWith("h") -> amount * 3600
                unitStr.startsWith("s") -> amount
                else -> amount * 60
            }
            val durationMinutes = when {
                unitStr.startsWith("h") -> amount * 60
                unitStr.startsWith("s") -> maxOf(1, amount / 60)
                else -> amount
            }
            val unitDisplay = when {
                unitStr.startsWith("h") -> "hour(s)"
                unitStr.startsWith("s") -> "second(s)"
                else -> "minute(s)"
            }
            return ActionRequest(
                actionType = ActionType.SET_TIMER,
                parameters = mapOf(
                    "durationMinutes" to durationMinutes.toString(),
                    "durationSeconds" to durationSeconds.toString(),
                    "label" to extractedLabel
                ),
                summary = "Start timer for $amount $unitDisplay",
                requiresConfirmation = false
            )
        }

        // Hinglish / Hindi: "15 minute ka timer lagao", "10 min timer laga do", "15 मिनट का टाइमर लगाओ"
        val patternHinglish = Pattern.compile(
            """(?i)(\d+)\s*(?:hours?|hrs?|ghante|minute|min|मिनट|सेकंड|second|sec|घंटे)\s*(?:ka|का)?\s*(?:timer|टाइमर)\s*(?:laga(?:o| do)|set karo|chalu karo|start karo|लगाओ|शुरू करो)?"""
        )
        val mHin = patternHinglish.matcher(clean)
        if (mHin.find()) {
            val amount = mHin.group(1)?.toIntOrNull() ?: 5
            val matchedText = mHin.group(0)?.lowercase().orEmpty()
            val isHours = matchedText.contains("ghante") || matchedText.contains("hour") || matchedText.contains("hr") || clean.contains("घंटे")
            val isSeconds = matchedText.contains("sec") || clean.contains("सेकंड")
            val durationSeconds = when {
                isHours -> amount * 3600
                isSeconds -> amount
                else -> amount * 60
            }
            val durationMinutes = when {
                isHours -> amount * 60
                isSeconds -> maxOf(1, amount / 60)
                else -> amount
            }
            return ActionRequest(
                actionType = ActionType.SET_TIMER,
                parameters = mapOf(
                    "durationMinutes" to durationMinutes.toString(),
                    "durationSeconds" to durationSeconds.toString(),
                    "label" to extractedLabel
                ),
                summary = "Start timer for $amount ${if (isHours) "hour(s)" else if (isSeconds) "second(s)" else "minute(s)"}",
                requiresConfirmation = false
            )
        }

        // Ambiguous timer start without duration: "Set a timer", "Start a timer"
        if (Regex("""(?i)^(?:set|start|create)\s+(?:an?\s+)?timer$""").matches(clean) ||
            lower == "timer lagao" || clean == "टाइमर लगाओ"
        ) {
            return ActionRequest(
                actionType = ActionType.SET_TIMER,
                parameters = mapOf(
                    "ambiguityReason" to "MISSING_DURATION",
                    "label" to "Yuzin Timer"
                ),
                summary = "Start timer (duration needed)",
                requiresConfirmation = true,
                confirmationMessage = "How long should I set the timer for? (e.g., 5 minutes, 15 minutes)"
            )
        }

        return null
    }

    private fun parseAlarm(clean: String, lower: String): ActionRequest? {
        // Stop / silence ringing alarm or timer sound (EN/HI/Hinglish)
        val isStopAlarm = Regex("""(?i)\b(?:stop|silence|mute|dismiss|turn\s+off|quiet)\s+(?:the\s+|my\s+)?(?:alarm|ringing|chime|tune)\b""").containsMatchIn(lower) ||
            lower.contains("alarm band karo") || lower.contains("alarm roko") ||
            clean.contains("अलार्म बंद करो") || clean.contains("अलार्म रोको")
        if (isStopAlarm) {
            return ActionRequest(
                actionType = ActionType.MANAGE_TIMER,
                parameters = mapOf("operation" to "STOP_ALARM"),
                summary = "Stop ringing alarm",
                requiresConfirmation = false
            )
        }

        val patternEnglish = Pattern.compile("""(?i)\b(?:set\s+(?:an?\s+)?alarm\s+(?:for|at)\s+|wake\s+me\s+up\s+at\s+)(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""")
        val mEng = patternEnglish.matcher(clean)
        if (mEng.find()) {
            val hour = mEng.group(1)?.toIntOrNull() ?: 7
            val min = mEng.group(2)?.toIntOrNull() ?: 0
            val explicitAmPm = mEng.group(3)?.uppercase()
            if (hour !in 0..23 || min !in 0..59) {
                return null
            }
            if (explicitAmPm == null && hour in 1..12) {
                val formatted = "$hour:${min.toString().padStart(2, '0')}"
                return ActionRequest(
                    actionType = ActionType.SET_ALARM,
                    parameters = mapOf(
                        "hour" to hour.toString(),
                        "minute" to min.toString(),
                        "ambiguityReason" to "MISSING_AM_PM",
                        "label" to "Yuzin Alarm"
                    ),
                    summary = "Set alarm for $formatted (AM or PM needed)",
                    requiresConfirmation = true,
                    confirmationMessage = "Should I set the alarm for $formatted AM or $formatted PM?"
                )
            }
            val amPm = explicitAmPm ?: if (hour >= 12) "PM" else "AM"
            val displayHour = if (explicitAmPm == null && hour > 12) hour - 12 else if (explicitAmPm == null && hour == 0) 12 else hour
            return ActionRequest(
                actionType = ActionType.SET_ALARM,
                parameters = mapOf(
                    "hour" to displayHour.toString(),
                    "minute" to min.toString(),
                    "amPm" to amPm,
                    "label" to "Yuzin Alarm"
                ),
                summary = "Set alarm for $displayHour:${min.toString().padStart(2, '0')} $amPm",
                requiresConfirmation = false
            )
        }

        val patternHinglish = Pattern.compile("""(?i)(?:kal\s+)?(subah|sham|raat|dopahar|सुबह|शाम|रात|दोपहर)?\s*(\d{1,2})(?::(\d{2}))?\s*(?:baje|बजे)?\s*(?:ka|का)?\s*(?:alarm|अलार्म)\s*(?:laga(?:o| do)|set karo|लगाओ)?""")
        val mHin = patternHinglish.matcher(clean)
        if (mHin.find() && (clean.contains("alarm", true) || clean.contains("अलार्म"))) {
            val period = mHin.group(1)?.lowercase().orEmpty()
            val hour = mHin.group(2)?.toIntOrNull() ?: 7
            val min = mHin.group(3)?.toIntOrNull() ?: 0
            if (hour !in 0..23 || min !in 0..59) {
                return null
            }
            if (period.isBlank() && hour in 1..12) {
                val formatted = "$hour:${min.toString().padStart(2, '0')}"
                return ActionRequest(
                    actionType = ActionType.SET_ALARM,
                    parameters = mapOf(
                        "hour" to hour.toString(),
                        "minute" to min.toString(),
                        "ambiguityReason" to "MISSING_AM_PM",
                        "label" to "Yuzin Alarm"
                    ),
                    summary = "Set alarm for $formatted (AM or PM needed)",
                    requiresConfirmation = true,
                    confirmationMessage = "$formatted AM ka alarm lagaun ya $formatted PM ka?"
                )
            }
            val isPM = period in setOf("sham", "raat", "dopahar", "शाम", "रात", "दोपहर")
            val amPm = if (isPM && hour < 12) "PM" else if (hour >= 12) "PM" else "AM"
            return ActionRequest(
                actionType = ActionType.SET_ALARM,
                parameters = mapOf(
                    "hour" to hour.toString(),
                    "minute" to min.toString(),
                    "amPm" to amPm,
                    "label" to "Yuzin Alarm"
                ),
                summary = "Set alarm for $hour:${min.toString().padStart(2, '0')} $amPm",
                requiresConfirmation = false
            )
        }

        return null
    }

    private fun parseManageReminder(clean: String, lower: String, baseTimeMillis: Long): ActionRequest? {
        // 0. REPEAT / REMIND AGAIN / SNOOZE LAST OR NAMED REMINDER (before parseReminder steals "in 10 minutes")
        val isRepeatOrAgain = Regex("""(?i)\bremind\s+(?:me\s+)?again\b""").containsMatchIn(lower) ||
            Regex("""(?i)\b(?:repeat|snooze|delay|push\s+back)\s+(?:that|this|the|my|last|previous)?\s*(?:reminder|alert|it)?\b""").containsMatchIn(lower) ||
            lower.contains("phir se yaad") || lower.contains("phir se remind") || lower.contains("dobara yaad") ||
            clean.contains("फिर से याद") || clean.contains("थोड़ी देर बाद याद")

        val hasExplicitNewTaskBody = Regex("""(?i)\bremind\s+(?:me\s+)?again\s+(?:to|about)\s+\S+""").containsMatchIn(lower)
        if (isRepeatOrAgain && !hasExplicitNewTaskBody && !lower.contains("set a reminder") && !lower.contains("create a reminder")) {
            val amountMatch = Regex("""(\d+)\s*(hours?|hrs?|ghante|mins?|minutes?|घंटे|मिनट)?""", RegexOption.IGNORE_CASE).find(clean)
            val mins = if (amountMatch != null) {
                val rawAmt = amountMatch.groupValues[1].toIntOrNull() ?: 15
                val unit = amountMatch.groupValues[2].lowercase()
                when {
                    unit.startsWith("h") || unit.startsWith("g") || unit == "घंटे" -> (rawAmt * 60).coerceIn(1, 1440)
                    else -> rawAmt.coerceIn(1, 1440)
                }
            } else {
                15
            }
            val query = clean
                .replace(Regex("""(?i)\b(?:remind\s+(?:me\s+)?again|repeat|snooze|delay|push\s+back|that|this|last|previous|the|my|reminder|reminders|alert|it|in|for|after|baad|phir\s+se|yaad\s+dilana|dobara)\b"""), " ")
                .replace(Regex("""(?i)\b\d+\s*(?:hours?|hrs?|ghante|mins?|minutes?)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .trim(',', '.', ':', '-', ' ')
            val op = if (lower.contains("snooze")) "SNOOZE" else "REPEAT_OR_SNOOZE"
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = mapOf(
                    "operation" to op,
                    "query" to query,
                    "snoozeMinutes" to mins.toString()
                ),
                summary = if (op == "SNOOZE") {
                    "Snooze reminder${if (query.isNotBlank()) " \"$query\"" else ""} for $mins minutes"
                } else {
                    "Remind again${if (query.isNotBlank()) " for \"$query\"" else ""} in $mins minutes"
                },
                requiresConfirmation = false
            )
        }

        val mentionsReminder = lower.contains("reminder") || lower.contains("reminders") ||
            clean.contains("रिमाइंडर")
        if (!mentionsReminder) return null

        // 1. LIST reminders: "What reminders do I have today?", "Show upcoming reminders", "List my reminders"
        val isListIntent = listOf(
            "what reminders", "which reminders", "show my reminders", "show upcoming reminders",
            "upcoming reminders", "list reminders", "list my reminders", "my reminders",
            "reminders do i have", "today's reminders", "todays reminders",
            "reminders dikhao", "reminders kya hai", "kya reminders", "रिमाइंडर दिखाओ", "कौन से रिमाइंडर"
        ).any { lower.contains(it) || clean.contains(it) } ||
            (Regex("""(?i)^reminders?$""").matches(clean))

        if (isListIntent && !lower.contains("set ") && !lower.contains("create ") && !lower.contains("add ")) {
            val scope = when {
                lower.contains("today") || lower.contains("aaj") || clean.contains("आज") -> "TODAY"
                lower.contains("upcoming") || lower.contains("tomorrow") || lower.contains("kal") -> "UPCOMING"
                else -> "ALL"
            }
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = mapOf(
                    "operation" to "LIST",
                    "scope" to scope
                ),
                summary = "List ${scope.lowercase()} reminders",
                requiresConfirmation = false
            )
        }

        // 2. MOVE / EDIT reminder: "Move my gym reminder to 6 PM", "Reschedule call Mom reminder to tomorrow 9 AM"
        val moveMatch = Pattern.compile(
            """(?i)\b(?:move|reschedule|change|update|shift)\s+(?:my\s+|the\s+)?(.+?)\s+reminders?\s+(?:to|for|at)\s+(.+)$"""
        ).matcher(clean)
        if (moveMatch.find()) {
            val query = moveMatch.group(1)?.trim().orEmpty()
            val newTimeText = moveMatch.group(2)?.trim().orEmpty()
            val parsedTime = ProactiveTimeParser.parseDateTimeExpression(newTimeText, baseTimeMillis)
            val isAmbiguous = parsedTime == null || !parsedTime.hasExplicitTime || parsedTime.isAmPmAmbiguous
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = buildMap {
                    put("operation", "EDIT")
                    put("query", query)
                    put("newTimeText", newTimeText)
                    if (parsedTime != null) {
                        put("dueTime", parsedTime.epochMillis.toString())
                        put("isPastTime", parsedTime.isPastTime.toString())
                        if (parsedTime.targetDateMillis != null) {
                            put("targetDateMillis", parsedTime.targetDateMillis.toString())
                        }
                    }
                    if (isAmbiguous) {
                        put("ambiguityReason", "MISSING_TIME")
                    }
                },
                summary = "Move \"$query\" reminder to $newTimeText",
                requiresConfirmation = isAmbiguous && parsedTime?.isPastTime != true,
                confirmationMessage = if (isAmbiguous && parsedTime?.isPastTime != true) {
                    "What exact time should I move the \"$query\" reminder to?"
                } else null
            )
        }

        // Hinglish move: "gym reminder ko 6 baje kar do"
        val moveHinMatch = Pattern.compile(
            """(?i)(?:my\s+)?(.+?)\s+reminders?\s+ko\s+(.+?)\s+(?:par|pe|kar\s*do|shift\s*karo)"""
        ).matcher(clean)
        if (moveHinMatch.find()) {
            val query = moveHinMatch.group(1)?.trim().orEmpty()
            val newTimeText = moveHinMatch.group(2)?.trim().orEmpty()
            val parsedTime = ProactiveTimeParser.parseDateTimeExpression(newTimeText, baseTimeMillis)
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = buildMap {
                    put("operation", "EDIT")
                    put("query", query)
                    put("newTimeText", newTimeText)
                    if (parsedTime != null) {
                        put("dueTime", parsedTime.epochMillis.toString())
                        put("isPastTime", parsedTime.isPastTime.toString())
                    }
                },
                summary = "Move \"$query\" reminder to $newTimeText",
                requiresConfirmation = parsedTime == null || !parsedTime.hasExplicitTime,
                confirmationMessage = if (parsedTime == null || !parsedTime.hasExplicitTime) {
                    "What time should I move the \"$query\" reminder to?"
                } else null
            )
        }

        // 3. SNOOZE reminder: "Snooze my gym reminder", "Snooze reminder for 10 minutes"
        if (lower.contains("snooze")) {
            val minsMatch = Regex("""(\d+)\s*(?:min|minute|minutes)""", RegexOption.IGNORE_CASE).find(clean)
            val mins = (minsMatch?.groupValues?.get(1)?.toIntOrNull() ?: 15).coerceIn(1, 1440)
            val query = clean.replace(Regex("""(?i)\b(?:snooze|my|the|reminder|reminders|for|\d+\s*(?:min|minutes?))\b"""), "")
                .trim()
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = mapOf(
                    "operation" to "SNOOZE",
                    "query" to query,
                    "snoozeMinutes" to mins.toString()
                ),
                summary = "Snooze reminder${if (query.isNotBlank()) " \"$query\"" else ""} for $mins minutes",
                requiresConfirmation = false
            )
        }

        // 4. COMPLETE reminder: "Complete my gym reminder", "Mark gym reminder done"
        val compMatch = Pattern.compile(
            """(?i)\b(?:complete|finish|mark(?:\s+as)?\s+(?:done|complete|completed))\s+(?:my\s+|the\s+)?(.+?)\s+reminders?\b"""
        ).matcher(clean)
        val compSuffixMatch = Pattern.compile(
            """(?i)\bmark\s+(?:my\s+|the\s+)?(.+?)\s+reminders?\s+(?:as\s+)?(?:done|complete|completed)\b"""
        ).matcher(clean)
        val compQuery = when {
            compSuffixMatch.find() -> compSuffixMatch.group(1)?.trim().orEmpty()
            compMatch.find() -> compMatch.group(1)?.trim().orEmpty()
            else -> null
        }
        if (compQuery != null) {
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = mapOf(
                    "operation" to "COMPLETE",
                    "query" to compQuery
                ),
                summary = "Complete reminder \"$compQuery\"",
                requiresConfirmation = false
            )
        }

        // 5. CANCEL / DELETE reminder (REQUIRES CONFIRMATION!)
        val cancelMatch = Pattern.compile(
            """(?i)\b(?:cancel|delete|remove|clear|drop)\s+(?:my\s+|the\s+)?(.+?)\s+reminders?\b"""
        ).matcher(clean)
        val cancelHinMatch = Pattern.compile(
            """(?i)(.+?)\s+(?:wala\s+)?(?:reminder|रिमाइंडर)\s+(?:cancel|delete|hata|band|रद्द|हटा)\s*(?:karo|kar\s*do|करो)?"""
        ).matcher(clean)
        val cancelQuery = when {
            cancelMatch.find() -> cancelMatch.group(1)?.trim().orEmpty()
            cancelHinMatch.find() -> cancelHinMatch.group(1)?.trim().orEmpty()
            else -> null
        }
        if (cancelQuery != null) {
            return ActionRequest(
                actionType = ActionType.MANAGE_REMINDER,
                parameters = mapOf(
                    "operation" to "CANCEL",
                    "query" to cancelQuery
                ),
                summary = "Cancel reminder matching \"$cancelQuery\"",
                requiresConfirmation = true,
                confirmationMessage = "Are you sure you want to cancel your reminder matching \"$cancelQuery\"?"
            )
        }

        return null
    }

    private fun parseReminder(clean: String, lower: String, baseTimeMillis: Long): ActionRequest? {
        val proactive = ProactiveTimeParser.parseSchedule(clean, baseTimeMillis)
        if (proactive != null) {
            val title = proactive.title.trim()
            val contactQuery = extractCallContactQuery(title, clean)
            val params = mutableMapOf(
                "title" to title,
                "dueTime" to proactive.dueTimeEpochMillis.toString(),
                "recurrenceRule" to proactive.recurrenceRule,
                "isDailySummary" to proactive.isDailySummaryConfig.toString(),
                "isCheckIn" to proactive.isCheckInConfig.toString(),
                "isPastTime" to proactive.isPastTime.toString()
            )
            if (contactQuery != null) {
                params["isCallReminder"] = "true"
                params["contactQueryName"] = contactQuery
            }
            if (proactive.targetDateMillis != null) {
                params["targetDateMillis"] = proactive.targetDateMillis.toString()
            }
            if (proactive.ambiguityReason.isNotBlank()) {
                params["ambiguityReason"] = proactive.ambiguityReason
            }
            return ActionRequest(
                actionType = ActionType.CREATE_REMINDER,
                parameters = params,
                summary = "Remind to: \"$title\"",
                requiresConfirmation = proactive.isAmbiguous && !proactive.isPastTime,
                confirmationMessage = if (proactive.isPastTime) null else proactive.confirmationPrompt
            )
        }

        val patternEng = Pattern.compile("""(?i)\b(?:remind\s+me\s+to|set\s+a\s+reminder\s+to)\s+(.+?)(?:\s+(tomorrow|today|at|in)\s+(.+))?$""")
        val mEng = patternEng.matcher(clean)
        if (mEng.find()) {
            val title = mEng.group(1)?.trim().orEmpty()
            val timePart = mEng.group(3)?.trim() ?: ""
            val contactQuery = extractCallContactQuery(title, clean)
            val params = mutableMapOf(
                "title" to title,
                "time" to timePart
            )
            if (contactQuery != null) {
                params["isCallReminder"] = "true"
                params["contactQueryName"] = contactQuery
            }
            return ActionRequest(
                actionType = ActionType.CREATE_REMINDER,
                parameters = params,
                summary = "Remind to: \"$title\"${if (timePart.isNotBlank()) " at $timePart" else ""}",
                requiresConfirmation = timePart.isBlank(),
                confirmationMessage = if (timePart.isBlank()) "When should I remind you about \"$title\"?" else null
            )
        }

        return null
    }

    internal fun extractCallContactQuery(title: String, fullClean: String): String? {
        // 1. Hinglish / Hindi pattern: "<Name> ko call", "<Name> को कॉल", "<Name> ko phone"
        val hinPattern = Pattern.compile(
            """(?i)(?:^|\b)([a-zA-Z\u0900-\u097F][a-zA-Z0-9\u0900-\u097F.'\s-]{0,35}?)\s+(?:ko|को)\s+(?:call|phone|ring|कॉल|फोन)"""
        )
        for (source in listOf(title, fullClean)) {
            val mHin = hinPattern.matcher(source)
            if (mHin.find()) {
                val candidate = cleanExtractedContactName(mHin.group(1).orEmpty())
                if (candidate != null) return candidate
            }
        }

        // 2. English pattern: "call <Name>", "phone <Name>", "ring <Name>", "dial <Name>"
        val engPattern = Pattern.compile(
            """(?i)\b(?:call|phone|ring|dial)\s+([a-zA-Z\u0900-\u097F][a-zA-Z0-9\u0900-\u097F.'\s-]{0,40})"""
        )
        for (source in listOf(title, fullClean)) {
            val mEng = engPattern.matcher(source)
            if (mEng.find()) {
                val candidate = cleanExtractedContactName(mEng.group(1).orEmpty())
                if (candidate != null) return candidate
            }
        }
        return null
    }

    private fun cleanExtractedContactName(raw: String): String? {
        val stopWords = setOf(
            "about", "for", "regarding", "on", "at", "by", "in", "to", "back", "from",
            "tomorrow", "today", "tonight", "yesterday", "morning", "afternoon", "evening", "night",
            "kal", "aaj", "parso", "subah", "sham", "shaam", "raat", "dopahar",
            "next", "this", "every", "karna", "karne", "ka", "ki", "ke", "baje", "reminder"
        )
        val nonPersonTargets = setOf("me", "you", "it", "this", "that", "them", "back", "911", "112", "100")

        val tokens = raw.trim()
            .split(Regex("""\s+"""))
            .map { it.trim(',', '.', ':', ';', '!', '?') }
            .filter { it.isNotBlank() }

        val kept = mutableListOf<String>()
        for (token in tokens) {
            val lower = token.lowercase()
            if (lower in stopWords) break
            // Skip time tokens like "4pm", "10:30"
            if (lower.matches(Regex("""\d{1,2}(:\d{2})?(am|pm)?"""))) break
            kept.add(token)
        }

        val cleaned = kept.joinToString(" ").trim()
        if (cleaned.length < 2) return null
        if (cleaned.lowercase() in nonPersonTargets) return null
        // Skip generic article phrases like "a cab", "the doctor" if literally "a ..."/"the ..."
        if (cleaned.lowercase().startsWith("a ") || cleaned.lowercase().startsWith("an ") || cleaned.lowercase().startsWith("the ")) {
            val stripped = cleaned.replaceFirst(Regex("""(?i)^(?:a|an|the)\s+"""), "").trim()
            return stripped.takeIf { it.length >= 2 }
        }
        return cleaned
    }

    private fun parseManageNote(clean: String, lower: String): ActionRequest? {
        val mentionsNote = lower.contains("note") || lower.contains("notes") || clean.contains("नोट")
        if (!mentionsNote) return null

        // 1. DELETE note (REQUIRES CONFIRMATION!)
        val delMatch = Pattern.compile(
            """(?i)\b(?:delete|remove|erase)\s+(?:my\s+|the\s+)?(?:(.+?)\s+notes?|notes?\s+(?:about|called|titled|named)?\s*(.+))"""
        ).matcher(clean)
        if (delMatch.find()) {
            val query = (delMatch.group(1) ?: delMatch.group(2))?.trim().orEmpty()
            if (query.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_NOTE,
                    parameters = mapOf(
                        "operation" to "DELETE",
                        "query" to query
                    ),
                    summary = "Delete note matching \"$query\"",
                    requiresConfirmation = true,
                    confirmationMessage = "Are you sure you want to permanently delete the note matching \"$query\"?"
                )
            }
        }
        val delHin = Pattern.compile("""(?i)(.+?)\s+(?:wala\s+)?notes?\s+(?:delete|remove|hata)\s*(?:karo|kar\s*do)?""").matcher(clean)
        if (delHin.find()) {
            val query = delHin.group(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_NOTE,
                    parameters = mapOf("operation" to "DELETE", "query" to query),
                    summary = "Delete note matching \"$query\"",
                    requiresConfirmation = true,
                    confirmationMessage = "Are you sure you want to permanently delete the note matching \"$query\"?"
                )
            }
        }

        // 2. EDIT note: "Edit my deadline note to Monday", "Update note Shopping to buy eggs"
        val editMatch = Pattern.compile(
            """(?i)\b(?:edit|update|change)\s+(?:my\s+|the\s+)?(?:(.+?)\s+notes?|notes?\s+(?:about|called|titled)?\s*(.+?))\s+(?:to|with)\s+(.+)$"""
        ).matcher(clean)
        if (editMatch.find()) {
            val query = (editMatch.group(1) ?: editMatch.group(2))?.trim().orEmpty()
            val newContent = editMatch.group(3)?.trim().orEmpty()
            if (query.isNotBlank() && newContent.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_NOTE,
                    parameters = mapOf(
                        "operation" to "EDIT",
                        "query" to query,
                        "content" to newContent
                    ),
                    summary = "Update note \"$query\"",
                    requiresConfirmation = false
                )
            }
        }

        // 3. SEARCH / READ note: "Find notes about project", "Search my notes for deadline", "Read my project note"
        val searchMatch = Pattern.compile(
            """(?i)\b(?:find|search|lookup|look\s+up|read|get)\s+(?:my\s+|the\s+)?(?:notes?\s+(?:about|for|on|with|containing)?\s*(.+)|(.+?)\s+notes?)\b"""
        ).matcher(clean)
        if (searchMatch.find()) {
            val query = (searchMatch.group(1) ?: searchMatch.group(2))?.trim().orEmpty()
            if (query.isNotBlank() && !query.equals("all", true)) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_NOTE,
                    parameters = mapOf(
                        "operation" to "SEARCH",
                        "query" to query
                    ),
                    summary = "Search notes for \"$query\"",
                    requiresConfirmation = false
                )
            }
        }

        // 4. LIST notes: "Show my notes", "List all notes", "What notes do I have?"
        val isList = listOf(
            "show my notes", "show notes", "list notes", "list my notes", "what notes",
            "read my notes", "open my notes", "open notes", "mere notes dikhao", "notes dikhao", "नोट्स दिखाओ"
        ).any { lower.contains(it) || clean.contains(it) }
        if (isList) {
            return ActionRequest(
                actionType = ActionType.MANAGE_NOTE,
                parameters = mapOf("operation" to "LIST"),
                summary = "List saved notes",
                requiresConfirmation = false
            )
        }

        return null
    }

    private fun parseCreateNote(clean: String, lower: String): ActionRequest? {
        // "Save a note that my project deadline is Friday", "Save this idea in my notes: Build with Jetpack Compose", "Take a note: ..."
        val patternEng = Pattern.compile(
            """(?i)\b(?:save\s+(?:this\s+(?:idea\s+)?in\s+|to\s+)?(?:my\s+|a\s+)?notes?|save\s+a\s+note|take\s+a\s+note|create\s+(?:a\s+)?note|write\s+(?:a\s+)?note|make\s+(?:a\s+)?note|add\s+(?:a\s+)?note)\s*(?:about|that|:)?\s*(.*)"""
        )
        val mEng = patternEng.matcher(clean)
        if (mEng.find()) {
            val body = mEng.group(1)?.trim().orEmpty()
            if (body.isBlank()) {
                return ActionRequest(
                    actionType = ActionType.CREATE_NOTE,
                    parameters = mapOf("title" to "", "content" to "", "ambiguityReason" to "MISSING_CONTENT"),
                    summary = "Save Note",
                    requiresConfirmation = true,
                    confirmationMessage = "What would you like me to write in the note?"
                )
            }
            val title = if (body.length > 36) body.take(34) + "…" else body
            return ActionRequest(
                actionType = ActionType.CREATE_NOTE,
                parameters = mapOf(
                    "title" to title,
                    "content" to body
                ),
                summary = "Save Note: \"$title\"",
                requiresConfirmation = false
            )
        }

        val patternHin = Pattern.compile(
            """(?i)(?:notes?\s+mein\s+(?:likho|save\s+kar(?:\s*lo|o)|daal\s+do)|note\s+(?:banao|save\s+karo)|नोट्स\s+में\s+(?:सेव\s+करो|लिखो)|नोट\s+बनाओ)\s*:?\s*(.*)"""
        )
        val mHin = patternHin.matcher(clean)
        if (mHin.find()) {
            val body = mHin.group(1)?.trim().orEmpty()
            val content = if (body.isNotBlank()) body else clean
            val title = if (content.length > 36) content.take(34) + "…" else content
            return ActionRequest(
                actionType = ActionType.CREATE_NOTE,
                parameters = mapOf(
                    "title" to title,
                    "content" to content
                ),
                summary = "Save Note: \"$title\"",
                requiresConfirmation = false
            )
        }

        return null
    }

    private fun parseTask(clean: String, lower: String, baseTimeMillis: Long): ActionRequest? {
        // 1. LIST tasks: "What tasks are still pending?", "Show pending tasks", "Show overdue tasks", "Show completed tasks", "List my to-do list"
        val isListTasks = listOf(
            "what tasks", "which tasks", "pending tasks", "tasks are pending", "tasks are still pending",
            "completed tasks", "overdue tasks", "what's overdue", "whats overdue",
            "show my tasks", "list my tasks", "list tasks", "show to-do", "show todo",
            "kaunse tasks", "pending tasks dikhao", "task list dikhao", "टास्क दिखाओ", "पेंडिंग टास्क"
        ).any { lower.contains(it) || clean.contains(it) }
        if (isListTasks) {
            val filter = when {
                lower.contains("overdue") -> "OVERDUE"
                lower.contains("completed") || lower.contains("done") || lower.contains("finished") -> "COMPLETED"
                lower.contains("pending") || lower.contains("incomplete") || lower.contains("remaining") ||
                    lower.contains("open") || lower.contains("baaki") || clean.contains("पेंडिंग") -> "PENDING"
                else -> "ALL"
            }
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = mapOf(
                    "operation" to "LIST",
                    "filter" to filter
                ),
                summary = "List ${filter.lowercase()} tasks",
                requiresConfirmation = false
            )
        }

        // 2. UPDATE TASK DEADLINE: "Set deadline for shopping task to Friday 5 PM", "Update deadline of assignment to tomorrow"
        val deadlineMatch = Pattern.compile(
            """(?i)\b(?:set|update|change|move)\s+(?:the\s+)?deadline\s+(?:for|of)\s+(?:my\s+|the\s+)?(.+?)(?:\s+task)?\s+to\s+(.+)$"""
        ).matcher(clean)
        if (deadlineMatch.find()) {
            val taskTitle = deadlineMatch.group(1)?.trim().orEmpty()
            val deadlineText = deadlineMatch.group(2)?.trim().orEmpty()
            val parsed = ProactiveTimeParser.parseDateTimeExpression(deadlineText, baseTimeMillis)
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = buildMap {
                    put("operation", "UPDATE_DEADLINE")
                    put("title", taskTitle)
                    put("deadlineText", deadlineText)
                    if (parsed != null) {
                        put("dueTime", parsed.epochMillis.toString())
                        put("isPastTime", parsed.isPastTime.toString())
                    }
                },
                summary = "Update deadline for \"$taskTitle\" to $deadlineText",
                requiresConfirmation = false
            )
        }

        // 3. DELETE TASK (REQUIRES CONFIRMATION!)
        val patternDelete = Pattern.compile("""(?i)\b(?:delete|remove)\s+(?:my\s+|the\s+)?(?:task\s+)?(.+)""")
        val mDel = patternDelete.matcher(clean)
        if (mDel.find() && (lower.contains("task") || lower.contains("to-do") || lower.contains("todo"))) {
            val taskTitle = mDel.group(1)?.trim()
                ?.replace(Regex("""(?i)\b(?:task|to-?do|my|the)\b"""), "")
                ?.trim()
                .orEmpty()
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = mapOf(
                    "operation" to "DELETE",
                    "title" to taskTitle
                ),
                summary = "Delete Task: \"$taskTitle\"",
                requiresConfirmation = true,
                confirmationMessage = "Are you sure you want to permanently delete task: \"$taskTitle\"?"
            )
        }

        // 4. ADD TASK (must run before loose COMPLETE match so titles containing "finish"/"complete" are added)
        val patternAdd = Pattern.compile("""(?i)\b(?:add\s+(?:task\s+)?|put\s+)(.+?)\s+to\s+(?:my\s+)?(?:task\s+list|to-?do\s+list|tasks)\b""")
        val mAdd = patternAdd.matcher(clean)
        if (mAdd.find()) {
            val taskTitle = mAdd.group(1)?.trim().orEmpty().removeSurrounding("\"", "\"").removeSurrounding("'", "'")
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = mapOf(
                    "operation" to "ADD",
                    "title" to taskTitle
                ),
                summary = "Add Task: \"$taskTitle\"",
                requiresConfirmation = false
            )
        }

        val patternAddPrefix = Pattern.compile("""(?i)\b(?:add\s+(?:a\s+)?task|new\s+task|add\s+to-?do|create\s+(?:a\s+)?task)\s*:?\s*(.+)""")
        val mAddPrefix = patternAddPrefix.matcher(clean)
        if (mAddPrefix.find()) {
            val taskTitle = mAddPrefix.group(1)?.trim().orEmpty().removeSurrounding("\"", "\"")
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = mapOf(
                    "operation" to "ADD",
                    "title" to taskTitle
                ),
                summary = "Add Task: \"$taskTitle\"",
                requiresConfirmation = false
            )
        }

        val patternHin = Pattern.compile("""(?i)(?:task\s+list\s+mein|to\s*do\s*list\s+mein|टास्क\s+लिस्ट\s+में)\s*['"]?(.+?)['"]?\s*(?:add\s+karo|daal\s+do|जोड़ो)""")
        val mHin = patternHin.matcher(clean)
        if (mHin.find()) {
            val taskTitle = mHin.group(1)?.trim().orEmpty()
            return ActionRequest(
                actionType = ActionType.MANAGE_TASK,
                parameters = mapOf(
                    "operation" to "ADD",
                    "title" to taskTitle
                ),
                summary = "Add Task: \"$taskTitle\"",
                requiresConfirmation = false
            )
        }

        // 5. COMPLETE TASK: "Mark my shopping task complete", "Mark shopping as done", "Complete task finish my project"
        val markEndMatch = Pattern.compile(
            """(?i)\b(?:mark|set)\s+(?:my\s+|the\s+)?(.+?)\s+(?:task|to-?do)?\s*(?:as\s+)?(?:complete|completed|done|finished)\b"""
        ).matcher(clean)
        if (markEndMatch.find()) {
            val taskTitle = markEndMatch.group(1)?.trim()
                ?.replace(Regex("""(?i)\b(?:my|the|task|to-?do)\b"""), "")
                ?.trim()
                .orEmpty()
            if (taskTitle.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_TASK,
                    parameters = mapOf(
                        "operation" to "COMPLETE",
                        "title" to taskTitle
                    ),
                    summary = "Complete Task: \"$taskTitle\"",
                    requiresConfirmation = false
                )
            }
        }

        val patternComplete = Pattern.compile("""(?i)\b(?:complete|finish|mark\s+done)\s+(?:my\s+|the\s+)?(?:task\s+)?(.+)""")
        val mComp = patternComplete.matcher(clean)
        if (mComp.find() && (lower.contains("task") || lower.contains("to-do") || lower.contains("todo"))) {
            val taskTitle = mComp.group(1)?.trim()
                ?.replace(Regex("""(?i)\b(?:task|to-?do|my|the)\b"""), "")
                ?.trim()
                .orEmpty()
            if (taskTitle.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.MANAGE_TASK,
                    parameters = mapOf(
                        "operation" to "COMPLETE",
                        "title" to taskTitle
                    ),
                    summary = "Complete Task: \"$taskTitle\"",
                    requiresConfirmation = false
                )
            }
        }

        return null
    }

    private fun parseOpenApp(clean: String, lower: String): ActionRequest? {
        val knownApps = listOf(
            "spotify", "youtube", "whatsapp", "camera", "maps", "google maps", "chrome",
            "google chrome", "calculator", "settings", "clock", "gmail", "twitter", "instagram",
            "phone", "messages", "gallery", "photos", "linkedin", "telegram", "uber", "zomato"
        )

        val nonAppObjects = setOf(
            "question", "questions", "mind", "source", "ended", "door", "window",
            "file", "files", "tab", "tabs", "link", "url", "website", "site", "chat",
            "conversation", "arms", "house", "air", "field", "water", "letter", "secret",
            "book", "market", "session", "issue", "ticket", "pull request", "account",
            "eyes", "discussion", "topic"
        )

        fun isExcludedPhrase(candidate: String): Boolean {
            val cLower = candidate.trim().lowercase()
            if (cLower.isBlank() || cLower.length >= 32) return true
            if (cLower.startsWith("my ") || cLower.startsWith("a ") || cLower.startsWith("an ")) return true
            if (cLower.contains("note") || cLower.contains("task") ||
                cLower.contains("timer") || cLower.contains("reminder") ||
                cLower.contains("alarm") || cLower.contains("calendar")
            ) return true
            if (cLower in nonAppObjects) return true
            if (nonAppObjects.any { nonApp -> cLower.startsWith("$nonApp ") || cLower.endsWith(" $nonApp") }) {
                return true
            }
            return false
        }

        fun cleanCapturedApp(rawApp: String): String {
            return rawApp.trim()
                .replace(Regex("""(?i)^(?:up|the|my|app)\s+"""), "")
                .replace(Regex("""(?i)\s+(?:app|application|ko|for me|please|right now|now|on my phone)$"""), "")
                .replace(Regex("""(?i)\s+(?:app|application)$"""), "")
                .trim()
        }

        // Guard against conversational uses like "what is an open question" or "tell me about open source"
        val conversationalOpenPrefix = Regex("""(?i)\b(?:an|a|the|is|are|about|have|has|with|for)\s+(?:open|launch|start)\b""")
        if (!conversationalOpenPrefix.containsMatchIn(lower)) {
            val patternEng = Pattern.compile(
                """(?i)^(?:can you |could you |please |just |now )*(?:open(?:\s+up)?|launch|start(?:\s+the)?)\s+([a-zA-Z0-9][a-zA-Z0-9 ._-]{0,30})\b"""
            )
            val mEng = patternEng.matcher(clean)
            if (mEng.find()) {
                val app = cleanCapturedApp(mEng.group(1).orEmpty())
                if (!isExcludedPhrase(app)) {
                    return ActionRequest(
                        actionType = ActionType.OPEN_APP,
                        parameters = mapOf("appName" to app),
                        summary = "Open $app",
                        requiresConfirmation = false
                    )
                }
            }
        }

        val patternHin = Pattern.compile(
            """(?i)(?:^|\s+)(?:mere phone mein\s+|phone mein\s+|abhi\s+)?([a-zA-Z0-9\u0900-\u097F]+(?:\s+[a-zA-Z0-9\u0900-\u097F]+){0,2})\s+(?:app\s+|ko\s+)?(?:kholo|khol do|chalu karo|chalao|open karo|start karo|खोलो|खोल दो|चालू करो|शुरू करो)(?:\s+|$)"""
        )
        val mHin = patternHin.matcher(clean)
        if (mHin.find()) {
            val app = cleanCapturedApp(mHin.group(1).orEmpty())
            if (!isExcludedPhrase(app)) {
                return ActionRequest(
                    actionType = ActionType.OPEN_APP,
                    parameters = mapOf("appName" to app),
                    summary = "Open $app",
                    requiresConfirmation = false
                )
            }
        }

        for (ka in knownApps) {
            if (lower.contains("open $ka") || lower.contains("launch $ka") || lower.contains("$ka kholo")) {
                val formatted = ka.split(" ").joinToString(" ") { word ->
                    word.replaceFirstChar { it.uppercase() }
                }
                return ActionRequest(
                    actionType = ActionType.OPEN_APP,
                    parameters = mapOf("appName" to formatted),
                    summary = "Open $formatted",
                    requiresConfirmation = false
                )
            }
        }

        return null
    }

    private fun parseOpenUrl(clean: String, lower: String): ActionRequest? {
        val patternUrl = Pattern.compile("""(?i)\b(?:open|visit|go\s+to)\s+(https?://[^\s]+|[a-zA-Z0-9.-]+\.(?:com|org|io|dev|in|net|edu))\b""")
        val m = patternUrl.matcher(clean)
        if (m.find()) {
            var url = m.group(1)?.trim().orEmpty()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                url = "https://$url"
            }
            return ActionRequest(
                actionType = ActionType.OPEN_URL,
                parameters = mapOf("url" to url),
                summary = "Open link: $url",
                requiresConfirmation = false
            )
        }
        return null
    }

    private fun parseWebSearch(clean: String, lower: String): ActionRequest? {
        val pattern = Pattern.compile("""(?i)\b(?:search\s+the\s+web\s+for|search\s+online\s+for|google|web\s+par\s+search\s+karo|वेब\s+पर\s+खोजो)\s+(.+)""")
        val m = pattern.matcher(clean)
        if (m.find()) {
            val query = m.group(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return ActionRequest(
                    actionType = ActionType.SEARCH_WEB,
                    parameters = mapOf("query" to query),
                    summary = "Search web for \"$query\"",
                    requiresConfirmation = false
                )
            }
        }
        return null
    }

    private fun parseShareText(clean: String, lower: String): ActionRequest? {
        val pattern = Pattern.compile("""(?i)\b(?:share\s+this(?:\s+text|\s+message)?|share\s+message|yeh\s+share\s+karo|शेयर\s+करो)\s*:?\s*(.+)""")
        val m = pattern.matcher(clean)
        if (m.find()) {
            val textToShare = m.group(1)?.trim().orEmpty()
            return ActionRequest(
                actionType = ActionType.SHARE_TEXT,
                parameters = mapOf(
                    "text" to textToShare,
                    "title" to "Shared from Yuzin"
                ),
                summary = "Share text through Android share sheet",
                requiresConfirmation = true,
                confirmationMessage = "Are you sure you want to share this text externally: \"${textToShare.take(50)}\"?"
            )
        }
        return null
    }

    private fun parseViewCalendar(clean: String, lower: String): ActionRequest? {
        val calendarTriggers = listOf(
            "what do i have planned tomorrow", "what do i have planned today",
            "what do i have planned", "what's on my calendar", "whats on my calendar",
            "show my calendar", "view calendar", "check my schedule",
            "kal ka kya plan hai", "aaj ka kya plan hai", "calendar dikhao",
            "कल का क्या प्लान है", "शेड्यूल क्या है"
        )

        for (trigger in calendarTriggers) {
            if (lower.contains(trigger)) {
                val date = if (lower.contains("tomorrow") || lower.contains("kal") || lower.contains("कल")) "tomorrow" else "today"
                return ActionRequest(
                    actionType = ActionType.VIEW_CALENDAR,
                    parameters = mapOf("queryDate" to date),
                    summary = "Check calendar events for $date",
                    requiresConfirmation = false
                )
            }
        }
        return null
    }
}
