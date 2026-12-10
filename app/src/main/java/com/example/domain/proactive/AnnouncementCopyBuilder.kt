package com.example.domain.proactive

import com.example.data.model.ScheduledReminder
import com.example.data.model.UserProfile
import java.util.Locale

/**
 * Produces natural, non-robotic spoken announcement copy for timers and reminders
 * across English, Hindi, and Hinglish while reusing existing conversational formatting.
 */
object AnnouncementCopyBuilder {

    fun isHindiPreferred(languageCode: String, textHint: String = ""): Boolean {
        return languageCode.equals("Hindi", ignoreCase = true) ||
            languageCode.equals("hi", ignoreCase = true) ||
            textHint.any { it in '\u0900'..'\u097F' }
    }

    fun isHinglishPreferred(languageCode: String): Boolean {
        return languageCode.equals("Hinglish", ignoreCase = true)
    }

    fun buildTimerCompletionSpeech(
        label: String,
        durationMillis: Long,
        languageCode: String = "English",
        userName: String = "Friend"
    ): String {
        val cleanLabel = label.trim()
        val hasCustomLabel = cleanLabel.isNotBlank() &&
            !cleanLabel.equals("Yuzin Timer", ignoreCase = true) &&
            !cleanLabel.equals("Timer", ignoreCase = true)
        val safeName = userName.trim().ifBlank { "Friend" }

        return when {
            isHindiPreferred(languageCode, cleanLabel) -> {
                if (hasCustomLabel) {
                    "$safeName, आपका $cleanLabel टाइमर पूरा हो गया है।"
                } else {
                    "$safeName, आपका ${formatDurationHindi(durationMillis)} का टाइमर पूरा हो गया है।"
                }
            }
            isHinglishPreferred(languageCode) -> {
                if (hasCustomLabel) {
                    "$safeName, aapka $cleanLabel timer complete ho gaya hai."
                } else {
                    "$safeName, aapka ${formatDurationHinglish(durationMillis)} ka timer complete ho gaya hai."
                }
            }
            else -> {
                if (hasCustomLabel) {
                    "Time's up — your $cleanLabel timer is complete."
                } else {
                    "Time's up — your ${formatDurationEnglish(durationMillis)} timer is complete."
                }
            }
        }
    }

    fun buildSingleReminderSpeech(
        reminder: ScheduledReminder,
        profile: UserProfile
    ): ProactiveManager.FormattedReminderCopy {
        return ProactiveManager.ConversationalReminderFormatter.format(
            title = reminder.title,
            userName = profile.userName,
            languageCode = profile.primaryLanguage,
            contactDisplayName = reminder.contactDisplayName,
            contactPhoneNumber = reminder.contactPhoneNumber
        )
    }

    fun buildBatchDueRemindersSpeech(
        reminders: List<ScheduledReminder>,
        languageCode: String = "English",
        userName: String = "Friend"
    ): String {
        if (reminders.isEmpty()) return ""
        if (reminders.size == 1) {
            val single = reminders.first()
            return ProactiveManager.ConversationalReminderFormatter.format(
                title = single.title,
                userName = userName,
                languageCode = languageCode,
                contactDisplayName = single.contactDisplayName,
                contactPhoneNumber = single.contactPhoneNumber
            ).spokenAnnouncement
        }

        val safeName = userName.trim().ifBlank { "Friend" }
        val sorted = reminders.sortedBy { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
        val firstTitle = cleanReminderPhrase(sorted.first())
        val secondTitle = cleanReminderPhrase(sorted[1])
        val count = sorted.size
        val hasDevanagari = sorted.any { it.title.any { ch -> ch in '\u0900'..'\u097F' } }

        return when {
            isHindiPreferred(languageCode) || hasDevanagari -> {
                if (count == 2) {
                    "$safeName, आपके 2 रिमाइंडर अभी बाकी हैं: $firstTitle और $secondTitle।"
                } else {
                    "$safeName, आपके $count रिमाइंडर अभी बाकी हैं, सबसे पहले $firstTitle।"
                }
            }
            isHinglishPreferred(languageCode) -> {
                if (count == 2) {
                    "Hey $safeName, aapke 2 reminders abhi pending hain: $firstTitle aur $secondTitle."
                } else {
                    "Hey $safeName, aapke $count reminders abhi pending hain, sabse pehle $firstTitle."
                }
            }
            else -> {
                if (count == 2) {
                    "Hey $safeName, you have two reminders waiting: $firstTitle, and $secondTitle."
                } else {
                    "Hey $safeName, you have $count reminders due right now, starting with $firstTitle."
                }
            }
        }
    }

    private fun cleanReminderPhrase(reminder: ScheduledReminder): String {
        val displayName = reminder.contactDisplayName?.trim()?.takeIf { it.isNotBlank() }
        if (displayName != null) {
            return "call $displayName"
        }
        return reminder.title.trim()
            .replace(Regex("""^(remind me to|remember to|reminder to)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { "your scheduled reminder" }
    }

    private fun formatDurationEnglish(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return buildList {
            if (hours > 0L) add(if (hours == 1L) "1 hour" else "$hours hours")
            if (minutes > 0L) add(if (minutes == 1L) "1 minute" else "$minutes minutes")
            if (seconds > 0L && hours == 0L) add(if (seconds == 1L) "1 second" else "$seconds seconds")
        }.joinToString(" ").ifBlank { "countdown" }
    }

    private fun formatDurationHindi(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours घंटे $minutes मिनट"
            hours > 0L -> "$hours घंटे"
            minutes > 0L -> "$minutes मिनट"
            else -> "$seconds सेकंड"
        }
    }

    private fun formatDurationHinglish(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours hour $minutes minute"
            hours > 0L -> "$hours hour"
            minutes > 0L -> "$minutes minute"
            else -> "$seconds second"
        }.lowercase(Locale.ROOT)
    }
}
