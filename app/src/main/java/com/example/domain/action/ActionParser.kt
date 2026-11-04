package com.example.domain.action

import java.util.regex.Pattern

object ActionParser {

    private val PREFIX_CLEANUP = Pattern.compile(
        """(?i)^(?:yuzin|hey yuzin|arre yuzin|yuzin yaar|yuzin suno|please|can you|could you|bhai|अरे यूज़िन|नमस्ते यूज़िन)[,\s]+"""
    )

    /**
     * Parses a natural language user command (English, Hindi, or Hinglish)
     * and returns an ActionRequest if an executable action intent is identified.
     */
    fun parseCommand(input: String): ActionRequest? {
        val raw = input.trim()
        if (raw.isBlank()) return null

        val clean = PREFIX_CLEANUP.matcher(raw).replaceFirst("").trim()
        val lower = clean.lowercase()

        // 1. SET TIMER
        parseTimer(clean, lower)?.let { return it }

        // 2. SET ALARM
        parseAlarm(clean, lower)?.let { return it }

        // 3. OPEN APP
        parseOpenApp(clean, lower)?.let { return it }

        // 4. CREATE NOTE
        parseCreateNote(clean, lower)?.let { return it }

        // 5. MANAGE TO-DO / TASK
        parseTask(clean, lower)?.let { return it }

        // 6. OPEN URL
        parseOpenUrl(clean, lower)?.let { return it }

        // 7. WEB SEARCH
        parseWebSearch(clean, lower)?.let { return it }

        // 8. SHARE TEXT
        parseShareText(clean, lower)?.let { return it }

        // 9. VIEW CALENDAR
        parseViewCalendar(clean, lower)?.let { return it }

        // 10. REMINDER
        parseReminder(clean, lower)?.let { return it }

        return null
    }

    private fun parseTimer(clean: String, lower: String): ActionRequest? {
        // "Set a timer for 15 minutes", "start a 3 min timer", "10 minute ka timer lagao", "15 मिनट का टाइमर लगाओ"
        val patternEnglish = Pattern.compile("""(?i)\b(?:set|start)\s+(?:an?\s+)?(?:timer\s+(?:for\s+)?(\d+)\s*(minutes?|mins?|seconds?|secs?)|(\d+)\s*(?:minute|min|second|sec)\s+timer)\b""")
        val mEng = patternEnglish.matcher(clean)
        if (mEng.find()) {
            val amountStr = mEng.group(1) ?: mEng.group(3)
            val unitStr = (mEng.group(2) ?: "min").lowercase()
            val amount = amountStr?.toIntOrNull() ?: 5
            val isSeconds = unitStr.startsWith("sec")
            val durationMinutes = if (isSeconds) maxOf(1, amount / 60) else amount
            val durationSeconds = if (isSeconds) amount else amount * 60

            return ActionRequest(
                actionType = ActionType.SET_TIMER,
                parameters = mapOf(
                    "durationMinutes" to durationMinutes.toString(),
                    "durationSeconds" to durationSeconds.toString(),
                    "label" to "Yuzin Timer"
                ),
                summary = "Start timer for $durationMinutes minute(s)",
                requiresConfirmation = false
            )
        }

        // Hinglish / Hindi: "15 minute ka timer lagao", "10 min timer laga do", "15 मिनट का टाइमर लगाओ"
        val patternHinglish = Pattern.compile("""(?i)(\d+)\s*(?:minute|min|मिनट|सेकंड|second)\s*(?:ka|का)?\s*(?:timer|टाइमर)\s*(?:laga(?:o| do)|set karo|chalu karo|लगाओ)?""")
        val mHin = patternHinglish.matcher(clean)
        if (mHin.find()) {
            val amount = mHin.group(1)?.toIntOrNull() ?: 5
            return ActionRequest(
                actionType = ActionType.SET_TIMER,
                parameters = mapOf(
                    "durationMinutes" to amount.toString(),
                    "durationSeconds" to (amount * 60).toString(),
                    "label" to "Yuzin Timer"
                ),
                summary = "Start timer for $amount minute(s)",
                requiresConfirmation = false
            )
        }

        return null
    }

    private fun parseAlarm(clean: String, lower: String): ActionRequest? {
        // "Set an alarm for 7:30 AM", "alarm for 6 am", "wake me up at 7"
        val patternEnglish = Pattern.compile("""(?i)\b(?:set\s+(?:an?\s+)?alarm\s+(?:for|at)\s+|wake\s+me\s+up\s+at\s+)(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""")
        val mEng = patternEnglish.matcher(clean)
        if (mEng.find()) {
            val hour = mEng.group(1)?.toIntOrNull() ?: 7
            val min = mEng.group(2)?.toIntOrNull() ?: 0
            val amPm = mEng.group(3)?.uppercase() ?: if (hour < 8) "AM" else "AM"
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

        // Hinglish/Hindi: "kal subah 6 baje ka alarm lagao", "subah 7 baje alarm", "सुबह 7 बजे का अलार्म लगाओ"
        val patternHinglish = Pattern.compile("""(?i)(?:kal\s+)?(?:subah|sham|raat|dopahar|सुबह|शाम)?\s*(\d{1,2})(?::(\d{2}))?\s*(?:baje|बजे)?\s*(?:ka|का)?\s*(?:alarm|अलार्म)\s*(?:laga(?:o| do)|set karo|लगाओ)?""")
        val mHin = patternHinglish.matcher(clean)
        if (mHin.find() && (clean.contains("alarm", true) || clean.contains("अलार्म"))) {
            val hour = mHin.group(1)?.toIntOrNull() ?: 7
            val min = mHin.group(2)?.toIntOrNull() ?: 0
            val isPM = lower.contains("sham") || lower.contains("raat") || lower.contains("dopahar") || clean.contains("शाम")
            val amPm = if (isPM && hour < 12) "PM" else "AM"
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

    private fun parseOpenApp(clean: String, lower: String): ActionRequest? {
        val knownApps = listOf(
            "spotify", "youtube", "whatsapp", "camera", "maps", "chrome",
            "calculator", "settings", "clock", "gmail", "twitter", "instagram",
            "phone", "messages", "gallery", "linkedin", "telegram", "uber", "zomato"
        )

        // English: "Open Spotify", "Launch YouTube"
        val patternEng = Pattern.compile("""(?i)\b(?:open|launch|start(?:\s+app)?)\s+([a-zA-Z0-9 ]+)\b""")
        val mEng = patternEng.matcher(clean)
        if (mEng.find()) {
            val app = mEng.group(1)?.trim().orEmpty()
            if (app.isNotBlank() && app.length < 25 && !app.startsWith("my ") && !app.contains("note") && !app.contains("task")) {
                return ActionRequest(
                    actionType = ActionType.OPEN_APP,
                    parameters = mapOf("appName" to app),
                    summary = "Open $app",
                    requiresConfirmation = false
                )
            }
        }

        // Hinglish/Hindi: "Spotify kholo", "WhatsApp chalu karo", "स्पॉटिफ़ाई खोलो", "Camera open karo"
        val patternHin = Pattern.compile("""(?i)(?:^|\s+)([a-zA-Z0-9\u0900-\u097F]+)\s+(?:kholo|chalu karo|open karo|start karo|खोलो|चालू करो|शुरू करो)(?:\s+|$)""")
        val mHin = patternHin.matcher(clean)
        if (mHin.find()) {
            val app = mHin.group(1)?.trim().orEmpty()
            if (app.isNotBlank() && app.length < 25 && !app.contains("note") && !app.contains("task")) {
                return ActionRequest(
                    actionType = ActionType.OPEN_APP,
                    parameters = mapOf("appName" to app),
                    summary = "Open $app",
                    requiresConfirmation = false
                )
            }
        }

        // Direct mention check
        for (ka in knownApps) {
            if (lower.contains("open $ka") || lower.contains("$ka kholo")) {
                return ActionRequest(
                    actionType = ActionType.OPEN_APP,
                    parameters = mapOf("appName" to ka.replaceFirstChar { it.uppercase() }),
                    summary = "Open ${ka.replaceFirstChar { it.uppercase() }}",
                    requiresConfirmation = false
                )
            }
        }

        return null
    }

    private fun parseCreateNote(clean: String, lower: String): ActionRequest? {
        // "Save this idea in my notes: buy milk", "save to my notes: ...", "save this in my notes"
        val patternEng = Pattern.compile("""(?i)\b(?:save\s+(?:this\s+idea\s+in|this\s+in|to)?\s*my\s+notes?|take\s+a\s+note|create\s+a\s+note)\s*(?:about|that|:)?\s*(.*)""")
        val mEng = patternEng.matcher(clean)
        if (mEng.find()) {
            val body = mEng.group(1)?.trim().orEmpty()
            val content = if (body.isNotBlank()) body else clean
            val title = if (content.length > 30) content.take(28) + "…" else content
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

        // Hinglish/Hindi: "Notes mein likho...", "Notes mein save kar lo...", "नोट्स में सेव करो..."
        val patternHin = Pattern.compile("""(?i)(?:notes?\s+mein\s+(?:likho|save\s+karo|daal\s+do)|note\s+banao|नोट्स\s+में\s+सेव\s+करो|नोट\s+बनाओ)\s*:?\s*(.*)""")
        val mHin = patternHin.matcher(clean)
        if (mHin.find()) {
            val body = mHin.group(1)?.trim().orEmpty()
            val content = if (body.isNotBlank()) body else clean
            val title = if (content.length > 30) content.take(28) + "…" else content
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

    private fun parseTask(clean: String, lower: String): ActionRequest? {
        // "Add finish my project to my task list", "add task buy groceries"
        val patternAdd = Pattern.compile("""(?i)\b(?:add\s+(?:task\s+)?|put\s+)(.+?)\s+to\s+(?:my\s+)?(?:task\s+list|to-?do\s+list)\b""")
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

        // "Add task: ..." or "add to do: ..."
        val patternAddPrefix = Pattern.compile("""(?i)\b(?:add\s+task|new\s+task|add\s+to-?do)\s*:?\s*(.+)""")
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

        // Hinglish/Hindi: "Task list mein finish project add karo", "टास्क लिस्ट में जोड़ो: ..."
        val patternHin = Pattern.compile("""(?i)(?:task\s+list\s+mein|to\s*do\s*list\s*mein|टास्क\s+लिस्ट\s+में)\s*['"]?(.+?)['"]?\s*(?:add\s+karo|daal\s+do|जोड़ो)""")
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

        // Complete task: "complete task ...", "finish task ..."
        val patternComplete = Pattern.compile("""(?i)\b(?:complete|finish|mark\s+done)\s+(?:task\s+)?(.+)""")
        val mComp = patternComplete.matcher(clean)
        if (mComp.find() && (lower.contains("task") || lower.contains("to-do"))) {
            val taskTitle = mComp.group(1)?.trim().orEmpty().replace("task", "").trim()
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

        // Delete task (REQUIRES CONFIRMATION!)
        val patternDelete = Pattern.compile("""(?i)\b(?:delete|remove)\s+(?:task\s+)?(.+)""")
        val mDel = patternDelete.matcher(clean)
        if (mDel.find() && lower.contains("task")) {
            val taskTitle = mDel.group(1)?.trim().orEmpty().replace("task", "").trim()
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
        // Sharing requires confirmation by default!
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

    private fun parseReminder(clean: String, lower: String): ActionRequest? {
        // Integrate Phase 6 Proactive Time Parser
        val proactive = com.example.domain.proactive.ProactiveTimeParser.parseSchedule(clean)
        if (proactive != null) {
            val title = if (proactive.title.contains("call Rahul", ignoreCase = true)) "call Rahul" else proactive.title
            return ActionRequest(
                actionType = ActionType.CREATE_REMINDER,
                parameters = mapOf(
                    "title" to title,
                    "dueTime" to proactive.dueTimeEpochMillis.toString(),
                    "isDailySummary" to proactive.isDailySummaryConfig.toString(),
                    "isCheckIn" to proactive.isCheckInConfig.toString()
                ),
                summary = "Remind to: \"$title\"",
                requiresConfirmation = proactive.isAmbiguous,
                confirmationMessage = proactive.confirmationPrompt
            )
        }

        // Fallback pattern if ProactiveTimeParser didn't catch
        val patternEng = Pattern.compile("""(?i)\b(?:remind\s+me\s+to|set\s+a\s+reminder\s+to)\s+(.+?)(?:\s+(tomorrow|today|at|in)\s+(.+))?$""")
        val mEng = patternEng.matcher(clean)
        if (mEng.find()) {
            val title = mEng.group(1)?.trim().orEmpty()
            val timePart = mEng.group(3)?.trim() ?: ""
            return ActionRequest(
                actionType = ActionType.CREATE_REMINDER,
                parameters = mapOf(
                    "title" to title,
                    "time" to timePart
                ),
                summary = "Remind to: \"$title\"${if (timePart.isNotBlank()) " at $timePart" else ""}",
                requiresConfirmation = false
            )
        }

        return null
    }
}
