package com.example.domain.proactive

import com.example.data.model.MemoryItem
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.UserProfile
import com.example.data.model.UserTask
import java.util.Locale

data class CheckInSelection(
    val title: String,
    val message: String,
    val followUp: ProactiveFollowUp? = null,
    val relatedTaskTitle: String? = null,
    val relatedProjectTitle: String? = null,
    val sourceSessionId: String = ""
)

object ProactiveCheckInEngine {

    /**
     * Minimum cooldown interval enforced between proactive check-ins based on user frequency.
     * Supports Phase 12 levels (MINIMAL, LOW, BALANCED) and backwards-compatible legacy values.
     */
    fun minCooldownMillis(frequency: String): Long {
        return when (frequency.uppercase(Locale.ROOT)) {
            "MINIMAL" -> 48L * 3600_000L
            "LOW", "ONCE_DAILY" -> 24L * 3600_000L
            "BALANCED", "TWICE_DAILY" -> 8L * 3600_000L
            "EVERY_6_HOURS" -> 6L * 3600_000L
            "OFF" -> Long.MAX_VALUE
            else -> 24L * 3600_000L
        }
    }

    fun isFrequencyPermitted(
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val freq = profile.checkInFrequency.uppercase(Locale.ROOT)
        if (freq == "OFF") return false
        if (profile.lastCheckInDeliveredEpochMillis <= 0L) return true
        val elapsed = nowMillis - profile.lastCheckInDeliveredEpochMillis
        return elapsed >= minCooldownMillis(freq)
    }

    fun canDeliverCheckInNow(
        profile: UserProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!profile.proactiveEnabled || !profile.checkInsEnabled) return false
        if (profile.globalNotificationsPaused) return false
        if (!profile.followUpNotificationsEnabled) return false
        return isFrequencyPermitted(profile, nowMillis)
    }

    /**
     * Selects the highest-priority user-approved follow-up or approved task/project context.
     * - Never selects unapproved ("SUGGESTED") or sensitive follow-ups.
     * - Never repeatedly chases a follow-up that has already been followed up once and ignored.
     */
    fun selectNextCheckIn(
        profile: UserProfile,
        followUps: List<ProactiveFollowUp>,
        tasks: List<UserTask>,
        memories: List<MemoryItem>,
        nowMillis: Long = System.currentTimeMillis(),
        ownerId: String = "local_user"
    ): CheckInSelection? {
        val dueApproved = followUps
            .filter { item ->
                item.ownerId == ownerId &&
                    item.isUserApproved &&
                    !ProactiveFollowUpEngine.isSensitiveConversation(item.title) &&
                    !ProactiveFollowUpEngine.isSensitiveConversation(item.contextSnippet) &&
                    when (item.status) {
                        "APPROVED" -> {
                            // Never chase an ignored check-in repeatedly
                            item.followUpAttempts == 0 &&
                                (item.suggestedTimeEpochMillis == null || item.suggestedTimeEpochMillis <= nowMillis)
                        }
                        "SNOOZED" -> {
                            // Explicit user postponement is honored once due
                            item.followUpAttempts <= 2 &&
                                (item.snoozeUntilEpochMillis ?: Long.MAX_VALUE) <= nowMillis
                        }
                        else -> false
                    }
            }
            .sortedBy { it.snoozeUntilEpochMillis ?: it.suggestedTimeEpochMillis ?: it.createdAt }

        val targetFollowUp = dueApproved.firstOrNull()
        if (targetFollowUp != null) {
            val message = formatFollowUpMessage(targetFollowUp, profile)
            val title = when (targetFollowUp.category) {
                "INTERVIEW" -> "Interview Check-in"
                "CALL" -> "Call Check-in"
                "ASSIGNMENT" -> "Assignment Check-in"
                else -> "Companion Check-in"
            }
            return CheckInSelection(
                title = title,
                message = message,
                followUp = targetFollowUp,
                sourceSessionId = targetFollowUp.sourceSessionId
            )
        }

        // Fall back to approved active tasks or confirmed project memories
        val openTask = tasks.firstOrNull { !it.isCompleted && it.ownerId == ownerId }
        if (openTask != null) {
            return CheckInSelection(
                title = "Task Progress Check",
                message = formatTaskCheckInMessage(openTask.title, profile),
                relatedTaskTitle = openTask.title
            )
        }

        val projectMemory = memories.firstOrNull {
            it.isConfirmed && it.layer == "PROJECT" && !ProactiveFollowUpEngine.isSensitiveConversation(it.content)
        }
        if (projectMemory != null) {
            return CheckInSelection(
                title = "Plan Check-in",
                message = formatProjectCheckInMessage(projectMemory.content, profile),
                relatedProjectTitle = projectMemory.content
            )
        }

        return null
    }

    /**
     * Generates a considerate, natural-sounding check-in aligned with Yuzin's personality style.
     * Strictly avoids repetitive boilerplate, guilt, pressure, emotional manipulation,
     * fabricating outcomes, or claiming human feelings.
     */
    fun formatFollowUpMessage(followUp: ProactiveFollowUp, profile: UserProfile): String {
        val rawTitle = followUp.title.trim()
        val lower = rawTitle.lowercase(Locale.ROOT)
        val isPlayful = profile.conversationTone.contains("Playful", ignoreCase = true) && profile.humor >= 0.5f
        val isGentle = profile.conversationTone.contains("Gentle", ignoreCase = true) ||
            profile.conversationTone.contains("Supportive", ignoreCase = true)
        val isDirect = profile.conversationTone.contains("Direct", ignoreCase = true) || profile.directness >= 0.8f

        return when (followUp.category) {
            "INTERVIEW" -> when {
                isDirect -> "How did your interview go?"
                isPlayful -> "Quick check—how did the interview go?"
                else -> "How did your interview go? Feel free to share whenever you'd like."
            }
            "CALL" -> {
                val cleanTarget = rawTitle.removePrefix("Call ").removePrefix("call ").trim()
                val target = if (cleanTarget.isNotBlank()) "call $cleanTarget" else rawTitle.lowercase(Locale.ROOT)
                "You mentioned wanting to $target. Would you like to do that now?"
            }
            "ASSIGNMENT" -> when {
                isDirect -> "Did you get a chance to finish that assignment?"
                isGentle -> "Gentle check-in: did you get a chance to work on that assignment?"
                else -> "Did you get a chance to finish that assignment?"
            }
            "APPLICATION" -> "Checking in on your plan to ${lower.replaceFirstChar { it.lowercase(Locale.ROOT) }}. Any updates you want to note down?"
            else -> when {
                isDirect -> "Any progress on \"$rawTitle\"?"
                isGentle -> "When you have a moment, how is \"$rawTitle\" coming along?"
                else -> "You mentioned \"$rawTitle\" earlier—how is that going?"
            }
        }
    }

    private fun formatTaskCheckInMessage(taskTitle: String, profile: UserProfile): String {
        val isGentle = profile.conversationTone.contains("Gentle", ignoreCase = true)
        val isDirect = profile.conversationTone.contains("Direct", ignoreCase = true) || profile.directness >= 0.8f
        return when {
            isDirect -> "Quick status check on \"$taskTitle\"—done or still open?"
            isGentle -> "Checking in lightly on \"$taskTitle\". Would you like to mark it done or move it to later?"
            else -> "Quick check-in on \"$taskTitle\"—did you get a chance to tackle it, or want to move it?"
        }
    }

    private fun formatProjectCheckInMessage(projectContent: String, profile: UserProfile): String {
        val snippet = projectContent.take(60).trim()
        return if (profile.directness >= 0.8f) {
            "Where do things stand with \"$snippet\"?"
        } else {
            "Following up on your plan: \"$snippet\". Would you like to review next steps?"
        }
    }
}
