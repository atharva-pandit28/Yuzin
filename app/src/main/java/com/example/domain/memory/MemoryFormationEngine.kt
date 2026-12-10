package com.example.domain.memory

import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import java.util.regex.Pattern

sealed class MemoryFormationResult {
    data class NewMemory(val memory: MemoryItem) : MemoryFormationResult()
    data class UpdateMemory(val existingId: Long, val updated: MemoryItem) : MemoryFormationResult()
    object Ignored : MemoryFormationResult()
}

/**
 * Intelligent formation engine:
 * Extracts structured memories from natural conversation, strictly classifies
 * CONFIRMED facts vs INFERRED preferences, enforces privacy blacklisting,
 * and handles conflict updates when user information evolves.
 */
object MemoryFormationEngine {

    // Regex patterns for explicit declarations (CONFIRMED facts)
    private val PROJECT_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:i am|i'm|we are|we're)\s+(?:building|working on|developing|creating|coding)\s+(?:an?\s+)?([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:my project is|our project is|the app is called)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:we decided to use|i chose|i am using|switched to)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:my goal is to|planning to|aiming to)\s+([^.,\n!]+)""")
    )

    private val SEMANTIC_FACT_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:i am a|i'm a|i work as a)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:i live in|i'm from|based in|i moved to|now i live in|actually i live in)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:i love|i really like|my favorite\s+\w+\s+is)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:i am vegetarian|i'm vegan|i don't eat meat)\b"""),
        Pattern.compile("""(?i)\b(?:i have\s+(?:a|an|\d+)\s+(?:dog|cat|pet|kid|child|car))\s*([^.,\n!]*)""")
    )

    private val EPISODIC_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:i just|today i|finally)\s+(?:passed|graduated|started a new job|launched|finished|completed)\s+([^.,\n!]+)"""),
        Pattern.compile("""(?i)\b(?:celebrating|celebrated)\s+([^.,\n!]+)""")
    )

    private val INTERACTION_CONFIRMED_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:speak in|talk to me in|reply in)\s+(hinglish|hindi|english)\b"""),
        Pattern.compile("""(?i)\b(?:keep (?:it|your answers?|replies?)\s+(?:short|concise|brief|to the point))\b"""),
        Pattern.compile("""(?i)\b(?:be more direct|give (?:me )?straight answers?|roast me|feel free to roast)\b"""),
        Pattern.compile("""(?i)\b(?:always explain in detail|give detailed answers?)\b""")
    )

    private val PROCEDURAL_PATTERNS = listOf(
        Pattern.compile("""(?i)\b(?:always\s+(?:use|include|format|explain|reply with)|never\s+(?:use|include)|prefer\s+step[- ]by[- ]step)\s+([^.,\n!]+)""")
    )

    /**
     * Analyzes a user message and returns a candidate memory or null.
     */
    fun extractMemoryFromUserMessage(
        userMessage: String,
        existingMemories: List<MemoryItem>
    ): MemoryFormationResult {
        val trimmed = userMessage.trim()
        if (trimmed.length < 5) return MemoryFormationResult.Ignored

        // Privacy check - NEVER save passwords, tokens, API keys, financial PII, or sensitive personal categories
        if (MemoryPrivacyFilter.containsSensitiveData(trimmed) ||
            MemoryPrivacyFilter.classifySensitivity(trimmed) != MemorySensitivity.SAFE
        ) {
            return MemoryFormationResult.Ignored
        }

        // Do not store fleeting mood / casual chatter / momentary stress as permanent long-term facts
        if (isTransientCasualOrMoodRemark(trimmed)) {
            return MemoryFormationResult.Ignored
        }

        // 0. Check for explicit Procedural workflow rules (CONFIRMED)
        for (pattern in PROCEDURAL_PATTERNS) {
            val m = pattern.matcher(trimmed)
            if (m.find()) {
                val detail = m.group(0)?.trim().orEmpty()
                if (detail.length >= 6) {
                    val candidate = MemoryItem(
                        category = "Procedural",
                        content = detail.take(160),
                        confidence = MemoryCertainty.CONFIRMED.displayName,
                        layer = MemoryLayer.PROCEDURAL.name,
                        sourceContext = "Procedural preference: \"$trimmed\""
                    )
                    return resolveConflicts(candidate, existingMemories)
                }
            }
        }

        // 1. Check for explicit Interaction rules (CONFIRMED)
        for (pattern in INTERACTION_CONFIRMED_PATTERNS) {
            val m = pattern.matcher(trimmed)
            if (m.find()) {
                val matched = m.group(0)?.trim().orEmpty()
                val content = when {
                    matched.contains("hinglish", true) -> "User explicitly requested replies in Hinglish"
                    matched.contains("hindi", true) -> "User explicitly requested replies in Hindi"
                    matched.contains("english", true) -> "User explicitly requested replies in English"
                    matched.contains("short", true) || matched.contains("concise", true) || matched.contains("brief", true) ->
                        "User explicitly requested short, concise answers"
                    matched.contains("detailed", true) -> "User requested in-depth detailed answers"
                    matched.contains("roast", true) || matched.contains("direct", true) ->
                        "User prefers candid directness and witty banter"
                    else -> matched
                }
                val candidate = MemoryItem(
                    category = "Communication Style",
                    content = content,
                    confidence = MemoryCertainty.CONFIRMED.displayName,
                    layer = MemoryLayer.INTERACTION.name,
                    sourceContext = "User explicitly stated: \"$trimmed\""
                )
                return resolveConflicts(candidate, existingMemories)
            }
        }

        // 2. Check for Project memories (CONFIRMED)
        for (pattern in PROJECT_PATTERNS) {
            val m = pattern.matcher(trimmed)
            if (m.find()) {
                val detail = m.group(1)?.trim() ?: m.group(0)?.trim().orEmpty()
                if (detail.length >= 3 && !isGenericNoise(detail)) {
                    val candidate = MemoryItem(
                        category = "Project",
                        content = cleanMemorySummary(trimmed, detail),
                        confidence = MemoryCertainty.CONFIRMED.displayName,
                        layer = MemoryLayer.PROJECT.name,
                        sourceContext = "User mentioned: \"$trimmed\""
                    )
                    return resolveConflicts(candidate, existingMemories)
                }
            }
        }

        // 3. Check for Episodic milestones (CONFIRMED)
        for (pattern in EPISODIC_PATTERNS) {
            val m = pattern.matcher(trimmed)
            if (m.find()) {
                val detail = m.group(1)?.trim() ?: m.group(0)?.trim().orEmpty()
                if (detail.length >= 3) {
                    val candidate = MemoryItem(
                        category = "Milestone",
                        content = trimmed.take(120),
                        confidence = MemoryCertainty.CONFIRMED.displayName,
                        layer = MemoryLayer.EPISODIC.name,
                        sourceContext = "Shared milestone: \"$trimmed\""
                    )
                    return resolveConflicts(candidate, existingMemories)
                }
            }
        }

        // 4. Check for Semantic facts (CONFIRMED)
        for (pattern in SEMANTIC_FACT_PATTERNS) {
            val m = pattern.matcher(trimmed)
            if (m.find()) {
                val detail = m.group(1)?.trim() ?: m.group(0)?.trim().orEmpty()
                if (detail.isNotBlank() && !isGenericNoise(detail)) {
                    val candidate = MemoryItem(
                        category = "Fact",
                        content = trimmed.take(120),
                        confidence = MemoryCertainty.CONFIRMED.displayName,
                        layer = MemoryLayer.SEMANTIC.name,
                        sourceContext = "User shared: \"$trimmed\""
                    )
                    return resolveConflicts(candidate, existingMemories)
                }
            }
        }

        return MemoryFormationResult.Ignored
    }

    /**
     * Resolves updates/conflicts when user statements contradict or update prior memories.
     * E.g., user switched stack or changed preference.
     */
    fun resolveConflicts(
        candidate: MemoryItem,
        existingMemories: List<MemoryItem>
    ): MemoryFormationResult {
        // Look for existing memory in the same layer & category with similar or conflicting topic
        val existing = existingMemories.find { ex ->
            ex.layer == candidate.layer && (
                ex.category.equals(candidate.category, ignoreCase = true) && (
                    candidate.layer != MemoryLayer.SEMANTIC.name || isTopicConflict(ex.content, candidate.content)
                ) || isTopicConflict(ex.content, candidate.content)
            )
        }

        if (existing != null) {
            // If identical, ignore duplicate
            if (existing.content.equals(candidate.content, ignoreCase = true)) {
                return MemoryFormationResult.Ignored
            }
            // If this is an updated preference/state, update the existing memory!
            return MemoryFormationResult.UpdateMemory(
                existingId = existing.id,
                updated = existing.copy(
                    content = candidate.content,
                    confidence = candidate.confidence,
                    timestamp = System.currentTimeMillis(),
                    sourceContext = candidate.sourceContext
                )
            )
        }

        return MemoryFormationResult.NewMemory(candidate)
    }

    private fun isTransientCasualOrMoodRemark(text: String): Boolean {
        val lower = text.lowercase()
        val transientMarkers = listOf(
            "exhausted today", "feeling tired", "so tired", "failed my exam",
            "nothing just", "just normally", "kam kar raha", "kaam kar raha",
            "just chilling", "so frustrated", "rough day"
        )
        return transientMarkers.any { lower.contains(it) }
    }

    private fun isTopicConflict(oldText: String, newText: String): Boolean {
        val oldLower = oldText.lowercase()
        val newLower = newText.lowercase()

        // Language conflicts
        val languages = listOf("hinglish", "hindi", "english")
        val oldLang = languages.find { oldLower.contains(it) }
        val newLang = languages.find { newLower.contains(it) }
        if (oldLang != null && newLang != null && oldLang != newLang) return true

        // Verbosity conflicts
        val isOldShort = oldLower.contains("short") || oldLower.contains("concise")
        val isNewShort = newLower.contains("short") || newLower.contains("concise")
        val isOldDetailed = oldLower.contains("detail")
        val isNewDetailed = newLower.contains("detail")
        if ((isOldShort && isNewDetailed) || (isOldDetailed && isNewShort)) return true

        // Location / residence updates
        val locationMarkers = listOf("live in", "moved to", "based in", "from ")
        if (locationMarkers.any { oldLower.contains(it) } && locationMarkers.any { newLower.contains(it) }) {
            return true
        }

        // Tech stack switch conflicts (e.g., Flutter vs Kotlin, React vs Vue)
        val stacks = listOf("flutter", "kotlin", "compose", "react", "vue", "swift")
        val oldStack = stacks.find { oldLower.contains(it) }
        val newStack = stacks.find { newLower.contains(it) }
        if (oldStack != null && newStack != null && oldStack != newStack) return true

        return false
    }

    private fun cleanMemorySummary(fullPrompt: String, extractedSnippet: String): String {
        return if (extractedSnippet.length in 8..90) {
            extractedSnippet.replaceFirstChar { it.uppercase() }
        } else {
            fullPrompt.take(100).replaceFirstChar { it.uppercase() }
        }
    }

    private fun isGenericNoise(text: String): Boolean {
        val lower = text.lowercase().trim()
        val noise = listOf(
            "it", "this", "that", "something", "stuff", "a thing", "now", "here",
            "yes", "no", "ok", "okay", "sure", "fine", "cool", "thanks", "hello"
        )
        return noise.contains(lower) || lower.length < 3
    }
}
