package com.example.domain.conversation

import com.example.data.model.ConversationMessage
import com.example.domain.ai.DialogueContext
import com.example.domain.ai.DialogueContextTracker
import com.example.domain.ai.DialogueTransition
import java.util.Locale

/**
 * Phase 34 Central Conversation & Emotional Intelligence Coordinator on Android.
 * Coordinates conservative emotion recognition, multilingual adaptation, spoken optimization,
 * follow-up/correction/topic-return resolution, and safe Memory/Knowledge boundary telemetry
 * without blocking or altering active Gemini Firebase AI Logic routing.
 */
class ConversationIntelligenceEngine(
    val personalitySpec: YuzinPersonalitySpec = YuzinPersonalitySpec.DEFAULT,
    val emotionAnalyzer: EmotionContextAnalyzer = EmotionContextAnalyzer()
) {
    private val leadingVoiceFillerRegex = Regex("""^(?:um+|uh+|er+|ah+)[,.\s]+""", RegexOption.IGNORE_CASE)

    private val ambiguousOnlyPrompts = setOf(
        "fix it", "fix this", "explain this", "explain that", "what about it",
        "which is better", "which one is better", "compare them", "do it",
        "help with this", "summarize it", "translate this", "check this",
        "why?", "why", "how?", "how"
    )

    private val taskMarkers = listOf("set a timer", "remind me", "take a note", "alarm", "open ")
    private val codingMarkers = listOf("```", "def ", "class ", "kotlin", "python", "sql", "traceback", "compile", "bug", "gradle", "coroutine")
    private val researchMarkers = listOf("latest", "current", "news", "research", "compare multiple sources")

    fun normalizeInput(rawText: String, fromVoice: Boolean = false): String {
        var text = (rawText)
            .replace(Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\u200B\uFEFF]"""), "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        if (fromVoice) {
            var candidate = text.replace("\n", " ").trim()
            while (true) {
                val stripped = leadingVoiceFillerRegex.replace(candidate, "").trim()
                if (stripped == candidate || stripped.isEmpty()) break
                candidate = stripped
            }
            if (candidate.isNotEmpty()) {
                text = candidate
            }
        }
        return text.replace(Regex("[ \t]+"), " ").lines().joinToString("\n") { it.trim() }.trim()
    }

    fun formatForSpokenOutput(rawReply: String, maxSentences: Int = 4): String {
        val clean = rawReply
            .replace(Regex("""```[\s\S]*?```"""), " code snippet ")
            .replace(Regex("""[*_`#>]"""), "")
            .replace(Regex("""\[([^\]]+)\]\([^\)]+\)"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clean.isEmpty()) return ""
        val sentences = clean.split(Regex("""(?<=[.!?।])\s+""")).filter { it.isNotBlank() }
        return if (sentences.size <= maxSentences) clean else sentences.take(maxSentences).joinToString(" ")
    }

    fun recordUserEmotionCorrection(
        ownerUid: String,
        conversationId: String,
        correctedEmotion: EmotionCategory,
        note: String = "Explicit user emotion correction"
    ) {
        emotionAnalyzer.contextManager.recordCorrection(
            ownerUid = ownerUid,
            conversationId = conversationId,
            correctedEmotion = correctedEmotion,
            note = note
        )
    }

    fun clearOwnerState(ownerUid: String): Int = emotionAnalyzer.contextManager.clearOwner(ownerUid)

    fun analyzeTurn(
        userMessage: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        ownerUid: String = "",
        conversationId: String = "",
        preferredLanguage: String? = null,
        dialogueContext: DialogueContext? = null,
        fromVoice: Boolean = false,
        spokenOutput: Boolean = false,
        conciseRequested: Boolean = false,
        memoryItemsCount: Int = 0,
        knowledgeChunksCount: Int = 0,
        degradedSubsystems: List<String> = emptyList()
    ): ConversationAnalysisResult {
        val normalized = normalizeInput(userMessage, fromVoice = fromVoice)
        val lower = normalized.lowercase(Locale.ROOT)
        val words = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }

        val resolvedDialogue = dialogueContext ?: DialogueContextTracker.analyze(
            userMessage = normalized,
            recentMessages = recentMessages,
            profileLanguage = preferredLanguage ?: "English"
        )

        val transition = when (resolvedDialogue.transition) {
            DialogueTransition.NEW_TOPIC -> TopicTransition.NEW_TOPIC
            DialogueTransition.CONTINUATION -> TopicTransition.CONTINUATION
            DialogueTransition.ORDINAL_OR_ANAPHORA -> TopicTransition.ORDINAL_OR_ANAPHORA
            DialogueTransition.USER_CORRECTION -> TopicTransition.USER_CORRECTION
            DialogueTransition.TOPIC_RETURN -> TopicTransition.TOPIC_RETURN
        }

        val lang = MultilingualConversationManager.detect(
            userMessage = normalized,
            history = recentMessages,
            preferredLanguage = preferredLanguage ?: resolvedDialogue.effectiveLanguage
        )

        val isCoding = codingMarkers.any { lower.contains(it) }
        val isTask = taskMarkers.any { lower.contains(it) }
        val isResearch = researchMarkers.any { lower.contains(it) }
        val isInformational = normalized.endsWith("?") ||
            listOf("what ", "why ", "how ", "explain ", "compare ", "summarize ").any { lower.startsWith(it) }
        val isTechnicalOrFactual = isCoding || isTask || isResearch ||
            (isInformational && listOf("feel", "upset", "sad", "depressed", "tired").none { lower.contains(it) })

        val (emotion, stylePlan) = emotionAnalyzer.analyze(
            userMessage = normalized,
            history = recentMessages,
            ownerUid = ownerUid,
            conversationId = conversationId,
            isTechnicalOrFactual = isTechnicalOrFactual,
            spokenOptimized = spokenOutput,
            conciseRequested = conciseRequested || listOf("brief", "short", "tl;dr").any { lower.contains(it) }
        )

        val intent = when {
            emotion.isDistress || stylePlan.empathyLevel in setOf("moderate", "high_crisis_safe") ->
                if (isTechnicalOrFactual) ConversationIntent.MIXED else ConversationIntent.EMOTIONAL_SUPPORT
            transition == TopicTransition.USER_CORRECTION -> ConversationIntent.CORRECTION
            isCoding -> ConversationIntent.CODING_DEBUGGING
            isTask -> ConversationIntent.TASK_EXECUTION
            isResearch -> ConversationIntent.RESEARCH
            isInformational -> ConversationIntent.INFORMATIONAL
            transition in setOf(TopicTransition.ORDINAL_OR_ANAPHORA, TopicTransition.CONTINUATION) ->
                ConversationIntent.CLARIFICATION_FOLLOWUP
            else -> ConversationIntent.CONVERSATIONAL_CHAT
        }

        val hasAnchor = !resolvedDialogue.resolvedReferent.isNullOrBlank() ||
            !resolvedDialogue.activeTopic.isNullOrBlank() ||
            words.size >= 5
        val needsClarification = !hasAnchor && (
            lower in ambiguousOnlyPrompts ||
                (words.size <= 2 && lower !in setOf("hi", "hey", "hello", "namaste", "thanks", "ok", "okay"))
            )
        val clarificationQuestion = if (needsClarification) {
            when (lang.effectiveLanguage) {
                "Hindi" -> "किस विषय या संदेश के बारे में बात कर रहे हो? थोड़ा संदर्भ बताओ।"
                "Hinglish" -> "Kis topic ya cheez ke baare mein puch rahe ho? Thoda context share karo."
                else -> "Which topic or item are you referring to? A quick bit of context will help me answer accurately."
            }
        } else null

        val telemetry = ContextAssemblyTelemetry(
            memoryItemsIncluded = memoryItemsCount,
            knowledgeChunksIncluded = knowledgeChunksCount,
            recentTurnsKept = recentMessages.size.coerceAtMost(12),
            olderSummaryIncluded = !resolvedDialogue.longConversationCarryoverSummary.isNullOrBlank(),
            degradedSubsystems = degradedSubsystems,
            priorityOrderVerified = true,
            memoryKnowledgeSeparated = true
        )

        return ConversationAnalysisResult(
            conversationId = conversationId,
            intent = intent,
            transition = transition,
            activeTopic = resolvedDialogue.activeTopic,
            resolvedReferent = resolvedDialogue.resolvedReferent,
            ordinalIndex = resolvedDialogue.ordinalIndex,
            correctionOverride = resolvedDialogue.correctionOverride,
            priorTopicAnchor = resolvedDialogue.priorTopicAnchor,
            needsClarification = needsClarification,
            clarificationQuestion = clarificationQuestion,
            extractiveOlderSummary = resolvedDialogue.longConversationCarryoverSummary,
            emotion = emotion,
            language = lang,
            stylePlan = stylePlan,
            normalizedInput = normalized,
            contextTelemetry = telemetry
        )
    }

    fun toDiagnosticsSnapshot(
        ownerUid: String,
        analysis: ConversationAnalysisResult,
        lastEvalReport: ConversationIntelEvalReport? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    ): ConversationIntelDiagnosticsSnapshot {
        return ConversationIntelDiagnosticsSnapshot(
            ownerUid = ownerUid,
            specVersion = personalitySpec.version,
            status = "active",
            lastConversationId = analysis.conversationId,
            lastIntent = analysis.intent,
            lastTransition = analysis.transition,
            lastEmotion = analysis.emotion.primaryEmotion,
            lastSecondaryEmotion = analysis.emotion.secondaryEmotion,
            lastAssessmentState = analysis.emotion.assessmentState,
            lastConfidence = analysis.emotion.confidence,
            lastCorrectedByUser = analysis.emotion.correctedByUser,
            lastCorrectionNote = analysis.emotion.correctionNote,
            lastCautionNote = analysis.emotion.cautionNote,
            lastEffectiveLanguage = analysis.language.effectiveLanguage,
            lastCodeMixed = analysis.language.codeMixed,
            lastRecommendedTone = analysis.stylePlan.recommendedTone,
            lastEmpathyLevel = analysis.stylePlan.empathyLevel,
            lastPacing = analysis.stylePlan.pacing,
            lastHumorAllowed = analysis.stylePlan.humorAllowed,
            lastSpokenOptimized = analysis.stylePlan.spokenOptimized,
            lastNeedsClarification = analysis.needsClarification,
            lastTelemetry = analysis.contextTelemetry,
            lastEvalReport = lastEvalReport,
            updatedAtMs = updatedAtMs
        )
    }
}
