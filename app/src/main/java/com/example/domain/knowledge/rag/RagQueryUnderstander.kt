package com.example.domain.knowledge.rag

import com.example.data.model.ConversationMessage
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.DialogueContext
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import java.util.Locale

data class QueryUnderstandingResult(
    val shouldRetrieveFromLibrary: Boolean,
    val skipReason: String? = null,
    val isAmbiguousNeedsClarification: Boolean = false,
    val clarificationPromptHint: String? = null,
    val expandedQuery: String,
    val subQueries: List<String>,
    val topicAnchorUsed: String? = null,
    val detectedLanguage: String = "English",
    val isTimeSensitiveQuery: Boolean = false
)

/**
 * Context-aware RAG query reformulator powered by Phase 21 [DialogueContextTracker].
 * - Resolves follow-up pronouns ("What are its stages?", "Tell me about the second one", "Iske fayde?").
 * - Preserves topic continuity ("Give me a practical example").
 * - Decomposes comparative/multi-part questions into targeted sub-queries.
 * - Flags genuinely ambiguous pronoun-only prompts that lack any session referent.
 * - Skips unnecessary retrieval for greetings, distress turns, and device actions.
 */
object RagQueryUnderstander {

    private val PURE_GREETING_REGEX = Regex(
        """^(hi|hii+|hello|hey|heyy+|yo|sup|namaste|namaskar|hola|good morning|good afternoon|good evening|good night|bye|goodbye|ok|okay|thanks|thank you|shukriya|dhanyavaad|kaise ho|kya haal|what's up|whats up)[!.,? ]*$""",
        RegexOption.IGNORE_CASE
    )

    private val PRONOUN_ONLY_FOLLOWUP_REGEX = Regex(
        """^(what about (it|that|this)\??|tell me more\??|more about (it|that|this)\??|explain (it|that|this)\??|why\??|how\??|and\??|iska kya\??|iske baare mein\??|aur batao\??|samjhao isko\??)$""",
        RegexOption.IGNORE_CASE
    )

    private val FOLLOWUP_REFERENCE_WORDS = setOf(
        "it", "its", "this", "that", "these", "those", "them", "they",
        "former", "latter", "first one", "second one", "third one", "last one",
        "example", "practical example", "stages", "steps", "advantages", "disadvantages",
        "iskaa", "iska", "iske", "iski", "uske", "uska", "ispar", "aur", "fayde", "nuksan",
        "इसके", "इसका", "इसकी", "उसके", "उसका", "चरण", "उदाहरण", "फायदे"
    )

    private val TIME_SENSITIVE_MARKERS = listOf(
        "latest", "today", "yesterday", "breaking", "live score", "current price",
        "stock price", "right now", "2025", "2026", "2027", "this week", "aaj", "taaza", "नवीनतम"
    )

    private val GENERIC_TOKEN_FILTER = setOf(
        "what", "are", "is", "the", "its", "it", "this", "that", "these", "those",
        "tell", "me", "more", "about", "explain", "give", "a", "an", "of", "for",
        "in", "on", "to", "with", "how", "why", "please", "simply", "compare",
        "difference", "between", "versus", "vs", "and", "kya", "hai", "hain",
        "batao", "samjhao", "iska", "iske", "iski", "ka", "ki", "ke"
    )

    fun understand(
        userMessage: String,
        dialogueContext: DialogueContext,
        recentMessages: List<ConversationMessage> = emptyList(),
        taskCategory: AiTaskCategory? = null,
        isDistress: Boolean = false
    ): QueryUnderstandingResult {
        val trimmed = userMessage.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val lang = dialogueContext.effectiveLanguage

        if (trimmed.isBlank()) {
            return QueryUnderstandingResult(
                shouldRetrieveFromLibrary = false,
                skipReason = "EMPTY_QUERY",
                expandedQuery = "",
                subQueries = emptyList(),
                detectedLanguage = lang
            )
        }

        if (isDistress) {
            return QueryUnderstandingResult(
                shouldRetrieveFromLibrary = false,
                skipReason = "DISTRESS_OR_SUPPORT",
                expandedQuery = trimmed,
                subQueries = emptyList(),
                detectedLanguage = lang
            )
        }

        if (taskCategory == AiTaskCategory.ANDROID_ACTION) {
            return QueryUnderstandingResult(
                shouldRetrieveFromLibrary = false,
                skipReason = "ANDROID_DEVICE_ACTION",
                expandedQuery = trimmed,
                subQueries = emptyList(),
                detectedLanguage = lang
            )
        }

        if (PURE_GREETING_REGEX.matches(trimmed)) {
            return QueryUnderstandingResult(
                shouldRetrieveFromLibrary = false,
                skipReason = "GREETING_OR_CASUAL",
                expandedQuery = trimmed,
                subQueries = emptyList(),
                detectedLanguage = lang
            )
        }

        val isTimeSensitive = TIME_SENSITIVE_MARKERS.any { lower.contains(it) }
        val topicAnchor = resolveBestTopicAnchor(trimmed, dialogueContext, recentMessages)

        // Pure pronoun/anaphora with NO prior topic context -> ask clarification instead of bad retrieval
        val hasSubstantiveOwnTerms = extractSubstantiveTerms(trimmed).isNotEmpty()
        if (!hasSubstantiveOwnTerms && topicAnchor.isNullOrBlank()) {
            return QueryUnderstandingResult(
                shouldRetrieveFromLibrary = false,
                skipReason = "AMBIGUOUS_NO_REFERENT",
                isAmbiguousNeedsClarification = true,
                clarificationPromptHint = when (lang) {
                    "Hindi" -> "कृपया स्पष्ट करें कि आप किस विषय या दस्तावेज़ के बारे में पूछ रहे हैं।"
                    "Hinglish" -> "Please thoda clear batao ki aap kis topic ya document ke baare mein pooch rahe ho."
                    else -> "Could you clarify which topic or document you are referring to?"
                },
                expandedQuery = trimmed,
                subQueries = emptyList(),
                topicAnchorUsed = null,
                detectedLanguage = lang,
                isTimeSensitiveQuery = isTimeSensitive
            )
        }

        val needsAnchorExpansion = dialogueContext.transition in setOf(
            DialogueTransition.ORDINAL_OR_ANAPHORA,
            DialogueTransition.CONTINUATION,
            DialogueTransition.TOPIC_RETURN
        ) || PRONOUN_ONLY_FOLLOWUP_REGEX.matches(trimmed) ||
            (FOLLOWUP_REFERENCE_WORDS.any { w -> containsWholeOrPhrase(lower, w) } &&
                topicAnchor != null &&
                !lower.contains(topicAnchor.lowercase(Locale.ROOT)))

        val expandedQuery = when {
            dialogueContext.transition == DialogueTransition.USER_CORRECTION &&
                !dialogueContext.correctionOverride.isNullOrBlank() -> {
                val corr = dialogueContext.correctionOverride.trim()
                if (lower.contains(corr.lowercase(Locale.ROOT))) trimmed else "$corr $trimmed".trim()
            }
            needsAnchorExpansion && !topicAnchor.isNullOrBlank() -> {
                "$topicAnchor $trimmed".trim()
            }
            else -> trimmed
        }

        val subQueries = decomposeMultiSubjectQueries(expandedQuery)

        return QueryUnderstandingResult(
            shouldRetrieveFromLibrary = true,
            skipReason = null,
            isAmbiguousNeedsClarification = false,
            clarificationPromptHint = null,
            expandedQuery = expandedQuery,
            subQueries = subQueries,
            topicAnchorUsed = if (expandedQuery != trimmed) topicAnchor else null,
            detectedLanguage = lang,
            isTimeSensitiveQuery = isTimeSensitive
        )
    }

    private fun resolveBestTopicAnchor(
        userMessage: String,
        dialogueContext: DialogueContext,
        recentMessages: List<ConversationMessage>
    ): String? {
        val candidates = listOfNotNull(
            dialogueContext.correctionOverride,
            dialogueContext.resolvedReferent,
            dialogueContext.priorTopicAnchor,
            dialogueContext.activeTopic
        ).map { it.trim() }.filter { it.length >= 3 }

        val firstClean = candidates.firstOrNull { cand ->
            !cand.equals(userMessage.trim(), ignoreCase = true) &&
                extractSubstantiveTerms(cand).isNotEmpty()
        }
        if (firstClean != null) return firstClean.take(120)

        // Fallback: inspect last prior non-greeting user question
        val priorUser = recentMessages.asReversed().firstOrNull { msg ->
            msg.sender == "user" &&
                msg.text.isNotBlank() &&
                !msg.text.trim().equals(userMessage.trim(), ignoreCase = true) &&
                !PURE_GREETING_REGEX.matches(msg.text.trim()) &&
                extractSubstantiveTerms(msg.text).isNotEmpty()
        }
        return priorUser?.text?.trim()?.take(120)
    }

    fun decomposeMultiSubjectQueries(query: String): List<String> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val lower = clean.lowercase(Locale.ROOT)

        // Comparative pattern: "Compare A and B" / "Difference between A and B" / "A vs B"
        val compareBetween = Regex(
            """(?i)(?:compare|difference between|contrast)\s+(.+?)\s+(?:and|with|vs\.?|versus)\s+(.+?)(?:[?.!]|$)"""
        ).find(clean)
        if (compareBetween != null) {
            val partA = compareBetween.groupValues[1].trim()
            val partB = compareBetween.groupValues[2].trim()
            val list = listOfNotNull(
                partA.takeIf { it.length >= 2 },
                partB.takeIf { it.length >= 2 },
                clean
            ).distinct()
            if (list.size >= 2) return list.take(4)
        }

        val vsSplit = Regex("""(?i)^(.+?)\s+(?:vs\.?|versus)\s+(.+?)(?:[?.!]|$)""").find(clean)
        if (vsSplit != null) {
            val partA = vsSplit.groupValues[1].trim()
            val partB = vsSplit.groupValues[2].trim()
            val list = listOfNotNull(
                partA.takeIf { it.length >= 2 },
                partB.takeIf { it.length >= 2 },
                clean
            ).distinct()
            if (list.size >= 2) return list.take(4)
        }

        // Multi-clause / multi-question split
        if (clean.count { it == '?' } >= 2 || lower.contains(" and also ") || lower.contains(";")) {
            val clauses = clean.split(Regex("""[?;]\s*|\band also\b""", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { extractSubstantiveTerms(it).isNotEmpty() }
                .distinct()
            if (clauses.size >= 2) {
                return (clauses + clean).distinct().take(4)
            }
        }

        return listOf(clean)
    }

    private fun extractSubstantiveTerms(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 2 && it !in GENERIC_TOKEN_FILTER && it !in FOLLOWUP_REFERENCE_WORDS }
    }

    private fun containsWholeOrPhrase(lowerText: String, term: String): Boolean {
        return if (term.contains(' ') || term.any { it in '\u0900'..'\u097F' }) {
            lowerText.contains(term)
        } else {
            Regex("""\b${Regex.escape(term)}\b""").containsMatchIn(lowerText)
        }
    }
}
