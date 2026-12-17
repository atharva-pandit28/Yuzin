package com.example.domain.orchestration

import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.UserProfile
import com.example.domain.agent.AgentTaskPlan
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.conversation.ConversationAnalysisResult
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.memory.MemoryPrivacyFilter

/**
 * Provider-independent context bridge combining Knowledge (Phase 32), Memory (Phase 33),
 * Conversation & Emotion Intel (Phase 34), and Agent Orchestration (Phase 35) with
 * token budgeting, history summarization, knowledge provenance, and secret redaction.
 */
object ProviderContextBridge {

    private val secretPatterns = listOf(
        Regex("""\bgsk_[A-Za-z0-9_-]{8,}\b"""),
        Regex("""\bsk-[A-Za-z0-9_-]{8,}\b"""),
        Regex("""\bAIza[0-9A-Za-z_-]{16,}\b"""),
        Regex("""Bearer\s+[A-Za-z0-9._-]{12,}""", RegexOption.IGNORE_CASE)
    )

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }

    fun redactSensitiveTokens(text: String): Pair<String, Int> {
        var out = text
        var count = 0
        for (pat in secretPatterns) {
            out = pat.replace(out) {
                count++
                "[REDACTED]"
            }
        }
        val filtered = MemoryPrivacyFilter.redactTechnicalError(out)
        if (filtered != out) {
            count++
            out = filtered
        }
        return out to count
    }

    fun buildUnifiedRequest(
        requestId: String,
        ownerUid: String,
        taskType: AiTaskRouteType,
        userMessage: String,
        systemInstruction: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        memories: List<MemoryItem> = emptyList(),
        knowledgeMatches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch> = emptyList(),
        conversationAnalysis: ConversationAnalysisResult? = null,
        agentTask: AgentTaskPlan? = null,
        profile: UserProfile? = null,
        targetProviderId: String = "gemini",
        targetModelId: String = ModelConfigRegistry.MODEL_BALANCED_FLASH,
        tokenBudget: Int = 4_096,
        maxOutputTokens: Int = 1_400
    ): UnifiedModelRequest {
        var redactedCount = 0
        val (safeUser, r1) = redactSensitiveTokens(userMessage.trim())
        redactedCount += r1

        val (safeSysBase, r2) = redactSensitiveTokens(systemInstruction.trim())
        redactedCount += r2

        val sysWithSignals = buildString {
            append(safeSysBase)
            if (conversationAnalysis != null) {
                if (isNotEmpty()) append("\n\n")
                append(
                    "[Phase 34 Signal] language=${conversationAnalysis.language.effectiveLanguage}, " +
                        "emotion=${conversationAnalysis.emotion.primaryEmotion.name}, " +
                        "tone=${conversationAnalysis.stylePlan.recommendedTone.name}"
                )
            }
            if (agentTask != null) {
                if (isNotEmpty()) append("\n")
                val agentDetail = agentTask.honestSummary.ifBlank { agentTask.goalSummary }.take(160)
                append("[Phase 35 Agent] state=${agentTask.state.name}, summary=$agentDetail")
            }
        }

        var remaining = (tokenBudget - estimateTokens(sysWithSignals) - estimateTokens(safeUser)).coerceAtLeast(0)

        // 1. Memories (up to 20% budget, excluding sensitive items when profile disables personal sharing)
        val memBudget = (remaining * 0.20).toInt()
        var memUsed = 0
        val memLines = mutableListOf<String>()
        val allowMemory = profile?.memoryEnabled ?: true
        if (allowMemory) {
            val sortedMemories = memories.sortedWith(
                compareByDescending<MemoryItem> { it.isConfirmed }
                    .thenByDescending { it.timestamp }
            )
            for (item in sortedMemories) {
                val (cleanContent, rMem) = redactSensitiveTokens(item.content.take(220))
                redactedCount += rMem
                val line = "[${item.category}] $cleanContent"
                val t = estimateTokens(line) + 4
                if (memUsed + t <= memBudget) {
                    memLines.add(line)
                    memUsed += t
                }
            }
        }
        remaining = (remaining - memUsed).coerceAtLeast(0)

        // 2. Knowledge Passages with Provenance (up to 35% budget)
        val knowBudget = (remaining * 0.35).toInt()
        var knowUsed = 0
        val knowPassages = mutableListOf<String>()
        val knowCitations = mutableListOf<String>()
        for (match in knowledgeMatches.sortedByDescending { it.score }) {
            val (cleanText, rKnow) = redactSensitiveTokens(match.chunk.content.take(420))
            redactedCount += rKnow
            val cite = match.attributionLine.ifBlank {
                "${match.chunk.sourceLabel} (${match.chunk.sectionTitle})"
            }
            val line = "[Source: $cite] $cleanText"
            val t = estimateTokens(line) + 6
            if (knowUsed + t <= knowBudget) {
                knowPassages.add(line)
                knowCitations.add(cite)
                knowUsed += t
            }
        }
        remaining = (remaining - knowUsed).coerceAtLeast(0)

        // 3. History continuity + compact summary of overflow turns
        val cleanedTurns = recentMessages
            .filter { it.text.isNotBlank() }
            .map { msg ->
                val (cleanTurn, rTurn) = redactSensitiveTokens(msg.text.trim())
                redactedCount += rTurn
                UnifiedChatTurn(
                    role = if (msg.sender.equals("user", ignoreCase = true)) "user" else "model",
                    content = cleanTurn,
                    timestampMs = msg.timestamp
                )
            }
            .let { list ->
                if (list.lastOrNull()?.role == "user" && list.lastOrNull()?.content == safeUser) {
                    list.dropLast(1)
                } else list
            }

        val keptReversed = mutableListOf<UnifiedChatTurn>()
        val overflow = mutableListOf<UnifiedChatTurn>()
        val summaryReserve = if (cleanedTurns.size > 4) (remaining / 5).coerceIn(40, 140) else 0
        val historyBudget = (remaining - summaryReserve).coerceAtLeast(0)
        var historyUsed = 0

        for (turn in cleanedTurns.asReversed()) {
            val t = estimateTokens(turn.content) + 6
            if (historyUsed + t <= historyBudget && keptReversed.size < 14) {
                keptReversed.add(turn)
                historyUsed += t
            } else {
                overflow.add(turn)
            }
        }
        val summaryText = if (overflow.isNotEmpty()) {
            val snippet = overflow.asReversed().takeLast(4).joinToString(" | ") {
                "${it.role}: ${it.content.take(64)}"
            }
            "(${overflow.size} earlier turn(s) condensed) $snippet"
        } else ""

        val totalEstimated = estimateTokens(sysWithSignals) +
            estimateTokens(safeUser) +
            memUsed + knowUsed + historyUsed + estimateTokens(summaryText)

        return UnifiedModelRequest(
            requestId = requestId,
            ownerUid = ownerUid,
            taskType = taskType,
            userMessage = safeUser,
            systemInstruction = sysWithSignals,
            historyTurns = keptReversed.asReversed(),
            earlierConversationSummary = summaryText,
            memoryContextLines = memLines,
            knowledgePassages = knowPassages,
            knowledgeCitations = knowCitations,
            maxOutputTokens = maxOutputTokens,
            targetProviderId = targetProviderId,
            targetModelId = targetModelId,
            estimatedInputTokens = totalEstimated,
            redactedSensitiveFieldCount = redactedCount
        )
    }
}
