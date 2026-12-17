package com.example.domain.conversation

enum class EmotionCategory(val displayLabel: String) {
    NEUTRAL("Neutral"),
    EXCITED_POSITIVE("Excited / Good News"),
    SAD_DISAPPOINTED("Sad / Disappointed"),
    FRUSTRATED_ANNOYED("Frustrated / Annoyed"),
    ANXIOUS_STRESSED("Anxious / Stressed"),
    TIRED_DRAINED("Tired / Drained"),
    CONFUSED_OVERWHELMED("Confused / Overwhelmed"),
    PLAYFUL_BANTER("Playful / Banter"),
    DISTRESS_CRISIS("Distress / Safety Care")
}

enum class EmotionAssessmentState(val displayLabel: String) {
    NEUTRAL("Neutral"),
    POSSIBLE_EMOTION("Possible Emotion"),
    CLEAR_EMOTION("Clear Signal"),
    MULTIPLE_SIGNALS("Mixed Signals"),
    UNCERTAIN("Uncertain"),
    INSUFFICIENT_CONTEXT("Insufficient Context"),
    USER_CORRECTED("User Corrected")
}

enum class ConversationIntent(val displayLabel: String) {
    INFORMATIONAL("Informational Q&A"),
    CODING_DEBUGGING("Coding & Debugging"),
    TASK_EXECUTION("Task & Reminder"),
    RESEARCH("Research & Evidence"),
    EMOTIONAL_SUPPORT("Emotional Support"),
    CONVERSATIONAL_CHAT("Casual Chat"),
    CLARIFICATION_FOLLOWUP("Follow-up Clarification"),
    CORRECTION("User Correction"),
    MIXED("Mixed Task + Emotion")
}

enum class TopicTransition(val displayLabel: String) {
    NEW_TOPIC("New Topic"),
    CONTINUATION("Continuation"),
    ORDINAL_OR_ANAPHORA("Follow-up Reference"),
    USER_CORRECTION("User Correction"),
    TOPIC_RETURN("Topic Return")
}

enum class ConversationTone(val displayLabel: String) {
    DIRECT_ANALYTICAL("Direct Analytical"),
    BALANCED_NATURAL("Balanced Natural"),
    WARM_SUPPORTIVE("Warm Supportive"),
    CALM_DEESCALATING("Calm De-escalating"),
    CONCISE_PRACTICAL("Concise Practical"),
    PLAYFUL_CONVERSATIONAL("Light Conversational"),
    GROUNDED_SAFE("Grounded Safety Care")
}

data class EmotionalSignal(
    val category: EmotionCategory,
    val evidenceType: String,
    val matchedCue: String,
    val weight: Float,
    val fromContext: Boolean = false
)

data class EmotionAnalysisResult(
    val primaryEmotion: EmotionCategory,
    val secondaryEmotion: EmotionCategory? = null,
    val assessmentState: EmotionAssessmentState,
    val confidence: Float,
    val signals: List<EmotionalSignal> = emptyList(),
    val isDistress: Boolean = false,
    val correctedByUser: Boolean = false,
    val correctionNote: String? = null,
    val cautionNote: String = ""
)

data class ResponseStylePlan(
    val recommendedTone: ConversationTone,
    val empathyLevel: String,
    val pacing: String,
    val humorAllowed: Boolean,
    val debateAllowed: Boolean,
    val spokenOptimized: Boolean = false,
    val maxSuggestedSentences: Int? = null,
    val directives: List<String> = emptyList()
)

data class MultilingualDetection(
    val effectiveLanguage: String,
    val detectedInputScript: String,
    val codeMixed: Boolean,
    val explicitSwitchRequested: String? = null,
    val spokenLocaleTag: String = "en-US",
    val preservedTechnicalTerms: List<String> = emptyList()
)

data class ContextAssemblyTelemetry(
    val memoryItemsIncluded: Int = 0,
    val knowledgeChunksIncluded: Int = 0,
    val recentTurnsKept: Int = 0,
    val olderSummaryIncluded: Boolean = false,
    val degradedSubsystems: List<String> = emptyList(),
    val priorityOrderVerified: Boolean = true,
    val memoryKnowledgeSeparated: Boolean = true
)

data class ConversationAnalysisResult(
    val conversationId: String = "",
    val intent: ConversationIntent,
    val transition: TopicTransition,
    val activeTopic: String? = null,
    val resolvedReferent: String? = null,
    val ordinalIndex: Int? = null,
    val correctionOverride: String? = null,
    val priorTopicAnchor: String? = null,
    val needsClarification: Boolean = false,
    val clarificationQuestion: String? = null,
    val extractiveOlderSummary: String? = null,
    val emotion: EmotionAnalysisResult,
    val language: MultilingualDetection,
    val stylePlan: ResponseStylePlan,
    val normalizedInput: String,
    val contextTelemetry: ContextAssemblyTelemetry = ContextAssemblyTelemetry()
) {
    fun buildAdaptationPromptDirective(): String = buildString {
        appendLine("CONVERSATION & EMOTIONAL CALIBRATION (internal guidance—never echo raw labels):")
        appendLine("- Language: ${language.effectiveLanguage} (spoken locale ${language.spokenLocaleTag}, codeMixed=${language.codeMixed})")
        if (language.preservedTechnicalTerms.isNotEmpty()) {
            appendLine("- Preserve exact technical identifiers untranslated where clearer: ${language.preservedTechnicalTerms.joinToString(", ")}")
        }
        appendLine("- Tone & Pacing: ${stylePlan.recommendedTone.displayLabel} | empathy=${stylePlan.empathyLevel} | pacing=${stylePlan.pacing}")
        if (!stylePlan.humorAllowed) {
            appendLine("- Tone Guardrail: Suspend humor, teasing, and sarcasm for this reply.")
        }
        if (!stylePlan.debateAllowed) {
            appendLine("- Debate Guardrail: Do not debate or push back aggressively right now.")
        }
        stylePlan.directives.forEach { appendLine("- $it") }
        if (needsClarification && !clarificationQuestion.isNullOrBlank()) {
            appendLine("- Ambiguity Check: No clear anchor found—ask one brief, helpful question such as \"$clarificationQuestion\" rather than guessing.")
        }
        if (emotion.correctedByUser) {
            appendLine("- User Emotion Clarification Active: Respect the user's stated state (${emotion.primaryEmotion.displayLabel}) cleanly without defending earlier assumptions.")
        }
    }.trim()
}

data class ConversationIntelEvalEntry(
    val id: String,
    val category: String,
    val passed: Boolean,
    val expectedSummary: String,
    val actualSummary: String
)

data class ConversationIntelEvalReport(
    val datasetVersion: String,
    val totalCases: Int,
    val passedCases: Int,
    val passRate: Float,
    val neutralFalsePositiveRate: Float,
    val entries: List<ConversationIntelEvalEntry> = emptyList(),
    val ranAtMs: Long = System.currentTimeMillis()
)

data class ConversationIntelDiagnosticsSnapshot(
    val ownerUid: String = "",
    val specVersion: String = YuzinPersonalitySpec.DEFAULT.version,
    val status: String = "empty_no_turns_yet",
    val lastConversationId: String = "",
    val lastIntent: ConversationIntent? = null,
    val lastTransition: TopicTransition? = null,
    val lastEmotion: EmotionCategory = EmotionCategory.NEUTRAL,
    val lastSecondaryEmotion: EmotionCategory? = null,
    val lastAssessmentState: EmotionAssessmentState = EmotionAssessmentState.NEUTRAL,
    val lastConfidence: Float = 0f,
    val lastCorrectedByUser: Boolean = false,
    val lastCorrectionNote: String? = null,
    val lastCautionNote: String = "",
    val lastEffectiveLanguage: String = "English",
    val lastCodeMixed: Boolean = false,
    val lastRecommendedTone: ConversationTone = ConversationTone.BALANCED_NATURAL,
    val lastEmpathyLevel: String = "none",
    val lastPacing: String = "balanced",
    val lastHumorAllowed: Boolean = true,
    val lastSpokenOptimized: Boolean = false,
    val lastNeedsClarification: Boolean = false,
    val lastTelemetry: ContextAssemblyTelemetry = ContextAssemblyTelemetry(),
    val lastEvalReport: ConversationIntelEvalReport? = null,
    val updatedAtMs: Long = 0L
)
