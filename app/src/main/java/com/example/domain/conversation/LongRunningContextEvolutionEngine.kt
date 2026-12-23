package com.example.domain.conversation

import java.util.Locale

enum class TopicTransitionType {
    SAME_TOPIC,
    SUBTOPIC_DRIFT,
    TOPIC_SWITCH,
    RETURN_TO_PRIOR
}

enum class ContextPriorityTier(val rank: Int) {
    CURRENT_TURN(1),
    ACTIVE_CORRECTION(2),
    PROJECT_CONTINUITY(3),
    OPEN_TOPIC(4),
    BACKGROUND_HISTORY(5)
}

data class ContextTurnItem(
    val turnId: String,
    val role: String,
    val text: String,
    val topic: String = "general",
    val isProjectFact: Boolean = false,
    val isCorrection: Boolean = false,
    val timestampMillis: Long = 0L
)

data class EvolvedContextAnalysis(
    val transition: TopicTransitionType,
    val resolvedReferenceTarget: String?,
    val correctionTarget: String?,
    val repetitionDetected: Boolean,
    val effectiveLanguage: String,
    val cautiousEmotionNote: String?,
    val prioritizedTurns: List<ContextTurnItem>
)

/**
 * Phase 50 Long-Running Context Evolution Engine.
 * Handles topic transitions, reference resolution, natural EN/HI/Hinglish corrections,
 * repetition avoidance, context prioritization, project continuity, and cautious emotion framing
 * (never pretending to know user feelings with certainty).
 */
class LongRunningContextEvolutionEngine {

    private val referenceTokens = setOf("it", "that", "this", "those", "ye", "woh", "yeh", "iska", "uska", "ise", "use")
    private val correctionPatterns = listOf(
        Regex("""(?i)\b(?:actually|no|nope|not\s+that|i\s+meant|correction|nahi|galat)\b[,:\s]+(?:make\s+it|use|set\s+it\s+to|change\s+to|matlab|baat\s+hai)?\s*(.+)""")
    )
    private val hinglishMarkers = setOf("kya", "hai", "hain", "mujhe", "batao", "karo", "nahi", "mera", "meri", "tum", "aap", "kaise", "kyun", "bahut", "thoda")
    private val hindiUnicode = Regex("""[\u0900-\u097F]""")
    private val cautiousEmotionHints = listOf(
        setOf("stressed", "overwhelmed", "anxious", "tensed", "pareshan") to "It sounds like things may feel a bit heavy right now — let's take it one step at a time.",
        setOf("excited", "happy", "awesome", "great", "khush") to "Sounds like things are going well!",
        setOf("frustrated", "stuck", "annoyed", "confused") to "It sounds like this part may be frustrating — I can break it down simply if you'd like."
    )

    fun analyzeTurn(
        currentText: String,
        history: List<ContextTurnItem>,
        recentAssistantReplies: List<String> = emptyList(),
        currentTopic: String = "general",
        maxContextTurns: Int = 8
    ): EvolvedContextAnalysis {
        val clean = currentText.trim()
        val lang = detectLanguage(clean)
        val tokens = tokenize(clean)

        val transition = detectTransition(clean, history, currentTopic)
        val resolvedRef = if (tokens.any { it in referenceTokens }) {
            history.lastOrNull { it.role == "user" || it.isProjectFact }?.text?.take(100)
        } else {
            null
        }

        val correctionTarget = correctionPatterns.firstNotNullOfOrNull { regex ->
            regex.find(clean)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        }

        val repetitionDetected = recentAssistantReplies.takeLast(3).any { prev ->
            similarity(prev, clean) >= 0.85
        }

        // Cautious framing only — never claim certainty about internal feelings
        val emotionNote = cautiousEmotionHints.firstOrNull { (hints, _) ->
            tokens.any { it in hints }
        }?.second

        val prioritized = history
            .sortedWith(
                compareBy<ContextTurnItem> { item ->
                    when {
                        item.isCorrection -> ContextPriorityTier.ACTIVE_CORRECTION.rank
                        item.isProjectFact -> ContextPriorityTier.PROJECT_CONTINUITY.rank
                        item.topic.equals(currentTopic, ignoreCase = true) -> ContextPriorityTier.OPEN_TOPIC.rank
                        else -> ContextPriorityTier.BACKGROUND_HISTORY.rank
                    }
                }.thenByDescending { it.timestampMillis }
            )
            .take(maxContextTurns.coerceAtLeast(1))

        return EvolvedContextAnalysis(
            transition = transition,
            resolvedReferenceTarget = resolvedRef,
            correctionTarget = correctionTarget,
            repetitionDetected = repetitionDetected,
            effectiveLanguage = lang,
            cautiousEmotionNote = emotionNote,
            prioritizedTurns = prioritized
        )
    }

    fun isDuplicateReply(candidateReply: String, recentAssistantReplies: List<String>): Boolean =
        recentAssistantReplies.takeLast(3).any { similarity(it, candidateReply) >= 0.82 }

    fun detectLanguage(text: String): String {
        if (hindiUnicode.containsMatchIn(text)) return "hi"
        val tokens = tokenize(text)
        return if (tokens.count { it in hinglishMarkers } >= 1) "hinglish" else "en"
    }

    private fun detectTransition(
        currentText: String,
        history: List<ContextTurnItem>,
        currentTopic: String
    ): TopicTransitionType {
        if (history.isEmpty()) return TopicTransitionType.SAME_TOPIC
        val lastSameTopic = history.lastOrNull { it.topic.equals(currentTopic, ignoreCase = true) }
        val priorDifferentTopic = history.dropLast(2).any {
            !it.topic.equals(currentTopic, ignoreCase = true) && similarity(it.text, currentText) >= 0.35
        }
        val simWithLast = similarity(history.last().text, currentText)
        return when {
            priorDifferentTopic && simWithLast < 0.2 -> TopicTransitionType.RETURN_TO_PRIOR
            lastSameTopic != null && similarity(lastSameTopic.text, currentText) >= 0.25 -> TopicTransitionType.SAME_TOPIC
            simWithLast >= 0.12 -> TopicTransitionType.SUBTOPIC_DRIFT
            else -> TopicTransitionType.TOPIC_SWITCH
        }
    }

    private fun similarity(a: String, b: String): Double {
        val sa = tokenize(a)
        val sb = tokenize(b)
        if (sa.isEmpty() || sb.isEmpty()) return 0.0
        val union = sa.union(sb).size.toDouble()
        return if (union == 0.0) 0.0 else sa.intersect(sb).size.toDouble() / union
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9\\u0900-\\u097f]+"))
            .filter { it.length >= 2 }
            .toSet()
}
