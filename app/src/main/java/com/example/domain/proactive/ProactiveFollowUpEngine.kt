package com.example.domain.proactive

import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserTask
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.memory.MemoryPrivacyFilter
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern

data class FollowUpCandidate(
    val title: String,
    val normalizedKey: String,
    val contextSnippet: String,
    val category: String,
    val suggestedTimeEpochMillis: Long?,
    val isTimingUnclear: Boolean,
    val confirmationPrompt: String
)

object ProactiveFollowUpEngine {

    private val SENSITIVE_PROACTIVE_TOPICS = listOf(
        "therapy", "therapist", "counseling", "counselling", "medication", "antidepressant",
        "diagnosis", "diagnosed", "biopsy", "chemo", "hospital", "emergency room", "surgery",
        "breakup", "broke up", "divorce", "cheated", "miscarriage", "funeral", "passed away",
        "died", "death", "debt", "bankruptcy", "eviction", "fired", "laid off", "panic",
        "anxiety attack", "trauma", "abuse", "assault", "court case", "lawsuit",
        "तलाक", "अस्पताल", "मौत", "कर्ज", "ब्रेकअप", "इलाज"
    )

    private val COMMITMENT_PATTERNS = listOf(
        // "I'll finish my assignment tomorrow", "I will submit the report by Friday"
        Pattern.compile("""(?i)\b(?:i['’]?ll|i\s+will|i['’]?m\s+going\s+to|i\s+plan\s+to|planning\s+to|need\s+to|have\s+to|got\s+to|gotta|must|want\s+to|wanna|should)\s+(.+)"""),
        // "I have an interview on Friday", "I've got a dentist appointment tomorrow"
        Pattern.compile("""(?i)\b(?:i\s+have|i['’]?ve\s+got|got)\s+(?:an?\s+)?((?:job\s+)?interview|exam|test|presentation|meeting|deadline|appointment|flight|submission|audition|demo|review|call|pitch)\b(.*)$"""),
        // "I haven't finished / submitted / called ... yet"
        Pattern.compile("""(?i)\b(?:i\s+haven['’]?t|havent|still\s+haven['’]?t|still\s+need\s+to|forgot\s+to|couldn['’]?t)\s+(.+)"""),
        // Hinglish / Hindi commitments: "mujhe kal assignment finish karna hai", "friday ko interview hai"
        Pattern.compile("""(?i)\b(?:mujhe|mujhko|humko)\s+(?:kal|parso|aaj|friday|monday|tuesday|wednesday|thursday|saturday|sunday|next\s+week|agle\s+hafte)?\s*(.+?)\s+(?:karna\s+hai|karni\s+hai|dena\s+hai|bhejna\s+hai|call\s+karna\s+hai|milna\s+hai)\b"""),
        Pattern.compile("""(?i)\b(?:mera|meri)\s+(.+?\b(?:interview|exam|test|assignment|meeting|presentation)\b.*?)\s+(?:hai|hoga)\b""")
    )

    private val FILLER_WORDS = setOf(
        "i", "ill", "i'll", "will", "am", "im", "i'm", "need", "to", "have", "got", "gotta",
        "want", "wanna", "plan", "planning", "going", "should", "must", "my", "the", "a", "an",
        "this", "that", "some", "yet", "still", "just", "really", "actually", "maybe", "probably",
        "today", "tomorrow", "tonight", "yesterday", "aaj", "kal", "parso", "next", "week",
        "weekend", "month", "after", "work", "later", "soon", "on", "at", "by", "for", "in",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "mujhe", "mera", "meri", "hai", "karna", "karni", "ko", "se", "mein", "pe"
    )

    fun isSensitiveConversation(text: String): Boolean {
        if (text.isBlank()) return false
        if (PersonalityPromptBuilder.isDistressContext(text)) return true
        if (MemoryPrivacyFilter.containsSensitiveData(text)) return true
        val lower = text.lowercase(Locale.ROOT)
        return SENSITIVE_PROACTIVE_TOPICS.any { topic ->
            if (topic.any { it.code > 127 }) lower.contains(topic)
            else Regex("""\b${Regex.escape(topic)}\b""").containsMatchIn(lower)
        }
    }

    /**
     * Inspects a conversational user message for a meaningful plan, commitment, or unfinished activity.
     * Returns a *suggestion* only — callers MUST ask user confirmation before activating follow-ups
     * or creating reminders.
     */
    fun detectCandidate(
        userMessage: String,
        nowMillis: Long = System.currentTimeMillis()
    ): FollowUpCandidate? {
        val raw = userMessage.trim()
        if (raw.length < 8 || raw.length > 260) return null
        if (raw.endsWith("?")) return null

        val lower = raw.lowercase(Locale.ROOT)
        // Skip factual questions and general chatter
        val questionStarters = listOf(
            "what ", "why ", "how ", "when ", "where ", "who ", "explain ", "define ",
            "tell me ", "can you ", "could you ", "do you ", "kya ", "kaise ", "kyun "
        )
        if (questionStarters.any { lower.startsWith(it) }) return null

        // Never build follow-ups from sensitive, emotional, or private credential text
        if (isSensitiveConversation(raw)) return null

        var matchedBody: String? = null
        for (pattern in COMMITMENT_PATTERNS) {
            val m = pattern.matcher(raw)
            if (m.find()) {
                val g1 = m.group(1)?.trim().orEmpty()
                val g2 = if (m.groupCount() >= 2) m.group(2)?.trim().orEmpty() else ""
                val combined = listOf(g1, g2).filter { it.isNotBlank() }.joinToString(" ").trim()
                if (combined.length >= 4) {
                    matchedBody = combined
                    break
                }
            }
        }
        if (matchedBody.isNullOrBlank()) return null

        val cleanTitle = cleanCommitmentTitle(matchedBody)
        if (cleanTitle.length < 4) return null

        val category = inferCategory(raw, cleanTitle)
        val normalizedKey = normalizeKey(cleanTitle)
        if (normalizedKey.isBlank()) return null

        val timing = resolveSuggestedTiming(raw, category, nowMillis)
        val safeSnippet = MemoryPrivacyFilter.sanitize(raw).take(140)

        val prompt = buildConfirmationPrompt(cleanTitle, category, raw, timing.isUnclear)

        return FollowUpCandidate(
            title = cleanTitle,
            normalizedKey = normalizedKey,
            contextSnippet = safeSnippet,
            category = category,
            suggestedTimeEpochMillis = timing.suggestedEpochMillis,
            isTimingUnclear = timing.isUnclear,
            confirmationPrompt = prompt
        )
    }

    fun normalizeKey(title: String): String {
        val tokens = title.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in FILLER_WORDS }
            .map { stemToken(it) }
            .distinct()
            .sorted()
        return tokens.joinToString(" ")
    }

    private fun stemToken(token: String): String {
        return when {
            token.length > 5 && token.endsWith("ing") -> token.dropLast(3)
            token.length > 4 && token.endsWith("ed") -> token.dropLast(2)
            token.length > 4 && token.endsWith("s") && !token.endsWith("ss") -> token.dropLast(1)
            else -> token
        }
    }

    fun areTitlesDuplicate(titleA: String, titleB: String): Boolean {
        val keyA = normalizeKey(titleA)
        val keyB = normalizeKey(titleB)
        if (keyA.isBlank() || keyB.isBlank()) return false
        if (keyA == keyB) return true

        val setA = keyA.split(" ").toSet()
        val setB = keyB.split(" ").toSet()
        val intersection = setA.intersect(setB).size
        val union = setA.union(setB).size
        if (union == 0) return false
        return intersection.toDouble() / union.toDouble() >= 0.70
    }

    fun findDuplicate(
        candidateKey: String,
        candidateTitle: String,
        existingFollowUps: List<ProactiveFollowUp>,
        existingReminders: List<ScheduledReminder> = emptyList(),
        existingTasks: List<UserTask> = emptyList(),
        ownerId: String = "local_user"
    ): ProactiveFollowUp? {
        val activeFollowUps = existingFollowUps.filter {
            it.ownerId == ownerId &&
                it.status in setOf("SUGGESTED", "APPROVED", "SNOOZED", "CONVERTED_REMINDER", "CONVERTED_TASK")
        }
        val matchFollowUp = activeFollowUps.firstOrNull {
            it.normalizedKey == candidateKey || areTitlesDuplicate(it.title, candidateTitle)
        }
        if (matchFollowUp != null) return matchFollowUp

        // Avoid suggesting something that already exists as an active reminder or pending task
        val dupReminder = existingReminders.any {
            it.ownerId == ownerId && !it.isCompleted && it.status != "CANCELLED" &&
                areTitlesDuplicate(it.title, candidateTitle)
        }
        val dupTask = existingTasks.any {
            it.ownerId == ownerId && !it.isCompleted &&
                areTitlesDuplicate(it.title, candidateTitle)
        }
        if (dupReminder || dupTask) {
            return ProactiveFollowUp(
                id = -1L,
                title = candidateTitle,
                normalizedKey = candidateKey,
                status = "CONVERTED_REMINDER",
                ownerId = ownerId
            )
        }
        return null
    }

    private fun cleanCommitmentTitle(rawBody: String): String {
        var cleaned = rawBody
            .replace(Regex("""(?i)[.!?]+$"""), "")
            .replace(Regex("""(?i)\b(?:after\s+work|next\s+week|this\s+weekend|this\s+week|on\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)|kal|aaj|parso|tomorrow|today|tonight|soon|later|yet|already)\b"""), "")
            .replace(Regex("""(?i)\b(?:at|by|around|before|after)\s+\d{1,2}(?::\d{2})?\s*(?:a\.?m\.?|p\.?m\.?|baje)?\b"""), "")
            .replace(Regex("""(?i)\b(?:please|just|actually|really|definitely)\b"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim(',', '.', ':', '-', ' ')

        if (cleaned.startsWith("that ", ignoreCase = true)) {
            cleaned = cleaned.substring(5).trim()
        }
        if (cleaned.isBlank()) return ""
        return cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }

    private fun inferCategory(raw: String, title: String): String {
        val combined = "$raw $title".lowercase(Locale.ROOT)
        return when {
            combined.contains("interview") || combined.contains("audition") -> "INTERVIEW"
            combined.contains("assignment") || combined.contains("homework") ||
                combined.contains("exam") || combined.contains("submission") -> "ASSIGNMENT"
            combined.contains("call ") || combined.contains("phone ") ||
                combined.contains("ring ") -> "CALL"
            combined.contains("application") || combined.contains("apply") ||
                combined.contains("resume") || combined.contains("job") -> "APPLICATION"
            combined.contains("meeting") || combined.contains("deadline") ||
                combined.contains("project") || combined.contains("report") -> "PLAN"
            else -> "GENERAL"
        }
    }

    private data class SuggestedTiming(
        val suggestedEpochMillis: Long?,
        val isUnclear: Boolean
    )

    private fun resolveSuggestedTiming(
        rawMessage: String,
        category: String,
        nowMillis: Long
    ): SuggestedTiming {
        val lower = rawMessage.lowercase(Locale.ROOT)

        // Phrases like "after work", "next week", "soon", "later" are inherently vague
        val hasVaguePhrase = lower.contains("after work") || lower.contains("next week") ||
            lower.contains("agle hafte") || lower.contains("this weekend") ||
            lower.contains("soon") || lower.contains("later") || lower.contains("sometime")

        val parsed = ProactiveTimeParser.parseDateTimeExpression(rawMessage, nowMillis)

        if (lower.contains("after work")) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 18)
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
            }
            return SuggestedTiming(cal.timeInMillis, isUnclear = true)
        }

        if (lower.contains("next week") || lower.contains("agle hafte") || rawMessage.contains("अगले हफ्ते")) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 7)
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return SuggestedTiming(cal.timeInMillis, isUnclear = true)
        }

        if (parsed != null && !parsed.isPastTime) {
            val checkInHour = if (category == "INTERVIEW") 18 else 19
            val cal = Calendar.getInstance().apply {
                timeInMillis = parsed.epochMillis
                if (!parsed.hasExplicitTime) {
                    set(Calendar.HOUR_OF_DAY, checkInHour)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }
            val unclear = hasVaguePhrase || !parsed.hasExplicitTime || parsed.isAmPmAmbiguous
            return SuggestedTiming(cal.timeInMillis, isUnclear = unclear)
        }

        // Default unclear timing -> suggest next day evening without committing anything
        val fallbackCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 18)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return SuggestedTiming(fallbackCal.timeInMillis, isUnclear = true)
    }

    private fun buildConfirmationPrompt(
        title: String,
        category: String,
        rawMessage: String,
        isTimingUnclear: Boolean
    ): String {
        val lower = rawMessage.lowercase(Locale.ROOT)
        return when (category) {
            "INTERVIEW" -> "Good luck with that. Would you like me to check in with you after your interview to see how it went?"
            "CALL" -> if (lower.contains("after work") || isTimingUnclear) {
                "You mentioned wanting to \"$title\". Should I save a follow-up check-in for later, or turn it into a reminder?"
            } else {
                "Would you like me to follow up on \"$title\"?"
            }
            "ASSIGNMENT" -> if (isTimingUnclear) {
                "Would you like me to check in on \"$title\"? Let me know what time works best if you'd like a reminder."
            } else {
                "Would you like me to check in on \"$title\"?"
            }
            else -> if (isTimingUnclear) {
                "It sounds like \"$title\" is on your radar. Want me to save this as a follow-up, or set a specific time for it?"
            } else {
                "Would you like me to follow up with you on \"$title\"?"
            }
        }
    }
}
