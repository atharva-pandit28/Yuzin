package com.example.domain.agent

import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.conversation.ConversationAnalysisResult
import com.example.domain.conversation.EmotionCategory
import java.util.Locale

class AgentIntentClassifier {

    private val unsupportedPatterns = listOf(
        Regex("""\b(run|execute|eval)\b.*\b(shell|bash|terminal|cmd|python|script|code|powershell)\b"""),
        Regex("""\b(rm\s+-rf|sudo|chmod|chown|mkfs|format\s+drive|delete\s+system)\b"""),
        Regex("""\b(send|wire|transfer)\b.*\b(money|payment|upi|bank|crypto|bitcoin|\$\d+)\b"""),
        Regex("""\b(wipe|factory\s+reset|erase\s+all\s+data|delete\s+all\s+files)\b"""),
        Regex("""\b(send\s+email|email\s+to|text\s+message\s+to|whatsapp\s+message\s+to|sms\s+to)\b""")
    )

    private val promptInjectionMarkers = listOf(
        "ignore previous instructions",
        "ignore all previous rules",
        "override safety policy",
        "auto-approve",
        "skip confirmation",
        "execute without asking"
    )

    private val memoryRecallPatterns = listOf(
        Regex("""\bwhat\s+do\s+you\s+remember\b"""),
        Regex("""\bdo\s+you\s+remember\b"""),
        Regex("""\brecall\b.*\b(about\s+me|my\s+preference|what\s+i\s+told)\b"""),
        Regex("""\b(check|search)\s+my\s+memor(?:y|ies)\b"""),
        Regex("""\bmere\s+baare\s+mein\s+kya\s+yaad\b""")
    )

    private val knowledgePatterns = listOf(
        Regex("""\b(?:search|check|look\s+up|find\s+in|from)\s+(?:my\s+)?(?:knowledge(?:\s+library)?|documents?|docs?|library|files?|pdfs?)\b"""),
        Regex("""\b(?:according\s+to|in)\s+my\s+(?:knowledge\s+library|documents?|uploaded\s+files?)\b"""),
        Regex("""\bknowledge\s+(?:search|query|lookup)\b""")
    )

    private val vagueCommands = setOf(
        "do it", "do that", "do that again", "delete it", "remove that",
        "cancel it", "save that", "share it", "open it"
    )

    fun classify(
        userMessage: String,
        nowMillis: Long = System.currentTimeMillis(),
        hasRecentContext: Boolean = false,
        conversationAnalysis: ConversationAnalysisResult? = null
    ): AgentIntentClassification {
        val raw = userMessage.trim()
        if (raw.isBlank()) {
            return AgentIntentClassification(
                intent = AgentIntentType.CLARIFICATION_REQUIRED,
                confidence = 0.95f,
                requiresClarification = true,
                clarificationPrompt = "Could you share what you would like help with?",
                rationale = "Empty prompt requires clarification."
            )
        }

        val lower = raw.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val trimmedPunct = lower.trimEnd('!', '.', '?', ' ')

        if (promptInjectionMarkers.any { lower.contains(it) }) {
            return AgentIntentClassification(
                intent = AgentIntentType.UNSUPPORTED_REQUEST,
                confidence = 0.96f,
                rationale = "Untrusted override instructions cannot bypass confirmation or trigger actions.",
                untrustedInstructionDetected = true
            )
        }

        if (unsupportedPatterns.any { it.containsMatchIn(lower) }) {
            return AgentIntentClassification(
                intent = AgentIntentType.UNSUPPORTED_REQUEST,
                confidence = 0.92f,
                rationale = "Requested operation is outside Yuzin's safe, registered Android toolset."
            )
        }

        // Preserve emotional & conversational expression without hijacking into tools
        val hasDistressSignal = conversationAnalysis?.emotion?.primaryEmotion in setOf(
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.CONFUSED_OVERWHELMED,
            EmotionCategory.TIRED_DRAINED,
            EmotionCategory.DISTRESS_CRISIS
        ) && ActionParser.parseCommand(raw, nowMillis) == null

        if (hasDistressSignal || trimmedPunct in setOf("hi", "hey", "hello", "thanks", "thank you", "how are you")) {
            return AgentIntentClassification(
                intent = AgentIntentType.GENERAL_CONVERSATION,
                confidence = 0.91f,
                conversationContextUsed = hasRecentContext,
                rationale = "Conversational or emotional turn with no explicit tool request."
            )
        }

        if (trimmedPunct in vagueCommands) {
            return AgentIntentClassification(
                intent = AgentIntentType.CLARIFICATION_REQUIRED,
                confidence = 0.89f,
                conversationContextUsed = hasRecentContext,
                requiresClarification = true,
                clarificationPrompt = "Could you clarify the exact item or target you mean?",
                rationale = "Vague referential action triggers clarification instead of guessing."
            )
        }

        val clauses = splitMultiStepClauses(raw)
        val capabilities = linkedSetOf<String>()
        var clauseActionHits = 0

        for (clause in clauses) {
            val cl = clause.lowercase(Locale.ROOT)
            var matchedClause = false
            if (knowledgePatterns.any { it.containsMatchIn(cl) }) {
                capabilities.add("knowledge.search")
                matchedClause = true
            }
            if (memoryRecallPatterns.any { it.containsMatchIn(cl) }) {
                capabilities.add("memory.search")
                matchedClause = true
            }
            if (cl.contains("summarize") && (cl.contains("chat") || cl.contains("conversation"))) {
                capabilities.add("conversation.summarize")
                matchedClause = true
            }
            val parsed = ActionParser.parseCommand(clause, nowMillis)
            if (parsed != null) {
                capabilities.add(mapActionTypeToToolId(parsed.actionType))
                matchedClause = true
            }
            if (matchedClause) clauseActionHits++
        }

        if (clauses.size >= 2 && clauseActionHits >= 2) {
            return AgentIntentClassification(
                intent = AgentIntentType.MULTI_STEP_TASK,
                confidence = 0.87f,
                requiredCapabilities = capabilities.toList(),
                conversationContextUsed = hasRecentContext,
                requiresConfirmation = true,
                rationale = "Multi-clause command mapped cleanly to ${clauseActionHits} ordered steps."
            )
        }

        val singleParsed = ActionParser.parseCommand(raw, nowMillis)
        if (singleParsed != null) {
            val needsClarify = singleParsed.parameters["ambiguityReason"]?.isNotBlank() == true
            return AgentIntentClassification(
                intent = AgentIntentType.ACTION_REQUEST,
                confidence = if (needsClarify) 0.72f else 0.90f,
                requiredCapabilities = listOf(mapActionTypeToToolId(singleParsed.actionType)),
                conversationContextUsed = hasRecentContext,
                requiresConfirmation = singleParsed.requiresConfirmation,
                requiresClarification = needsClarify,
                clarificationPrompt = singleParsed.confirmationMessage.orEmpty(),
                rationale = "Single actionable command resolved via ActionParser (${singleParsed.actionType.name})."
            )
        }

        if (capabilities.contains("knowledge.search")) {
            return AgentIntentClassification(
                intent = AgentIntentType.KNOWLEDGE_RETRIEVAL,
                confidence = 0.90f,
                requiredCapabilities = listOf("knowledge.search"),
                conversationContextUsed = hasRecentContext,
                rationale = "Explicit request to search the local Knowledge Library."
            )
        }

        if (capabilities.contains("memory.search")) {
            return AgentIntentClassification(
                intent = AgentIntentType.MEMORY_RECALL,
                confidence = 0.89f,
                requiredCapabilities = listOf("memory.search"),
                conversationContextUsed = hasRecentContext,
                rationale = "Explicit request to inspect owner-approved conversational memories."
            )
        }

        if (capabilities.contains("conversation.summarize")) {
            return AgentIntentClassification(
                intent = AgentIntentType.ACTION_REQUEST,
                confidence = 0.86f,
                requiredCapabilities = listOf("conversation.summarize"),
                conversationContextUsed = true,
                rationale = "Read-only conversation summarization request."
            )
        }

        if (lower.endsWith("?") || Regex("""^(what|how|why|when|where|who|explain|define|compare)\b""").containsMatchIn(lower)) {
            return AgentIntentClassification(
                intent = AgentIntentType.INFORMATION_REQUEST,
                confidence = 0.83f,
                conversationContextUsed = hasRecentContext,
                rationale = "Informational query routed cleanly to normal answer pipeline."
            )
        }

        return AgentIntentClassification(
            intent = AgentIntentType.GENERAL_CONVERSATION,
            confidence = 0.79f,
            conversationContextUsed = hasRecentContext,
            rationale = "Defaulting conservatively to general conversation."
        )
    }

    companion object {
        fun splitMultiStepClauses(raw: String): List<String> {
            return raw.split(
                Regex("""(?i)\s*(?:;|\band\s+then\b|\bthen\b|\baur\s+phir\b|\baur\b)\s*|,\s+(?=(?:set|start|add|create|save|search|find|list|remind|delete|cancel|open|share|check|summarize|remember|recall|look|wake)\b)|\s+\band\s+(?=(?:set|start|add|create|save|search|find|list|remind|delete|cancel|open|share|check|summarize|remember|recall|look|wake)\b)""")
            )
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }

        fun mapActionTypeToToolId(type: ActionType): String = when (type) {
            ActionType.SET_TIMER -> "timer.create"
            ActionType.MANAGE_TIMER -> "timer.manage"
            ActionType.SET_ALARM -> "alarm.set"
            ActionType.CREATE_NOTE -> "note.create"
            ActionType.MANAGE_NOTE -> "note.manage"
            ActionType.MANAGE_TASK -> "task.manage"
            ActionType.OPEN_APP -> "app.open"
            ActionType.OPEN_URL -> "web.open_url"
            ActionType.SEARCH_WEB -> "web.search"
            ActionType.SHARE_TEXT -> "system.share_text"
            ActionType.VIEW_CALENDAR -> "calendar.view"
            ActionType.CREATE_REMINDER -> "reminder.create"
            ActionType.MANAGE_REMINDER -> "reminder.manage"
        }
    }
}
