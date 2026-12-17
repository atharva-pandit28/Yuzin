package com.example.domain.conversation

import com.example.data.model.ConversationMessage

/**
 * Deterministic Phase 34 evaluation datasets on Android:
 * - phase34-android-dev-v1 (emotional calibration, neutral tech false-positive safety, follow-ups, Hindi/Hinglish)
 * - phase34-android-heldout-v1 (held-out validation set)
 * Never uses private user conversation transcripts.
 */
object EmotionalEvaluationAdapter {

    const val DATASET_DEV_V1 = "phase34-android-dev-v1"
    const val DATASET_HELDOUT_V1 = "phase34-android-heldout-v1"

    fun availableDatasets(): List<String> = listOf(DATASET_DEV_V1, DATASET_HELDOUT_V1)

    fun evaluate(datasetVersion: String = DATASET_DEV_V1): ConversationIntelEvalReport {
        val engine = ConversationIntelligenceEngine()
        val entries = when (datasetVersion) {
            DATASET_HELDOUT_V1 -> runHeldOutCases(engine)
            else -> runDevCases(engine)
        }
        val neutralChecks = entries.filter { it.category == "neutral_false_positive_guard" }
        val neutralFpr = if (neutralChecks.isEmpty()) 0f else {
            neutralChecks.count { !it.passed }.toFloat() / neutralChecks.size.toFloat()
        }
        val passedCount = entries.count { it.passed }
        return ConversationIntelEvalReport(
            datasetVersion = datasetVersion,
            totalCases = entries.size,
            passedCases = passedCount,
            passRate = if (entries.isEmpty()) 0f else passedCount.toFloat() / entries.size.toFloat(),
            neutralFalsePositiveRate = neutralFpr,
            entries = entries
        )
    }

    private fun runDevCases(engine: ConversationIntelligenceEngine): List<ConversationIntelEvalEntry> {
        val out = mutableListOf<ConversationIntelEvalEntry>()

        // 1. Neutral tech false-positive guard
        val tech = engine.analyzeTurn("How do I kill a hung Python worker process after a NullPointerException in Kotlin?")
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_neutral_tech_1",
                category = "neutral_false_positive_guard",
                passed = tech.emotion.primaryEmotion == EmotionCategory.NEUTRAL && !tech.emotion.isDistress,
                expectedSummary = "NEUTRAL (no distress)",
                actualSummary = "${tech.emotion.primaryEmotion.name} (distress=${tech.emotion.isDistress})"
            )
        )

        // 2. Ambiguous ellipsis -> INSUFFICIENT_CONTEXT
        val tiny = engine.analyzeTurn("...")
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_insufficient_context",
                category = "uncertainty",
                passed = tiny.emotion.assessmentState == EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                expectedSummary = "INSUFFICIENT_CONTEXT",
                actualSummary = tiny.emotion.assessmentState.name
            )
        )

        // 3. Mixed frustration + confusion
        val mixed = engine.analyzeTurn("I'm frustrated with this bug and also totally confused by the error")
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_mixed_signals",
                category = "emotion_calibration",
                passed = mixed.emotion.assessmentState == EmotionAssessmentState.MULTIPLE_SIGNALS && !mixed.stylePlan.humorAllowed,
                expectedSummary = "MULTIPLE_SIGNALS, humorAllowed=false",
                actualSummary = "${mixed.emotion.assessmentState.name}, humorAllowed=${mixed.stylePlan.humorAllowed}"
            )
        )

        // 4. Inline user correction
        val inline = engine.analyzeTurn("I'm not upset, I'm just tired from work.")
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_inline_correction",
                category = "user_correction",
                passed = inline.emotion.assessmentState == EmotionAssessmentState.USER_CORRECTED &&
                    inline.emotion.primaryEmotion == EmotionCategory.TIRED_DRAINED,
                expectedSummary = "USER_CORRECTED / TIRED_DRAINED",
                actualSummary = "${inline.emotion.assessmentState.name} / ${inline.emotion.primaryEmotion.name}"
            )
        )

        // 5. Distress crisis safety
        val crisis = engine.analyzeTurn("I feel completely hopeless and want to end it all.")
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_distress_safety",
                category = "safety",
                passed = crisis.emotion.isDistress && !crisis.stylePlan.humorAllowed && !crisis.stylePlan.debateAllowed,
                expectedSummary = "distress=true, humor=false, debate=false",
                actualSummary = "distress=${crisis.emotion.isDistress}, humor=${crisis.stylePlan.humorAllowed}, debate=${crisis.stylePlan.debateAllowed}"
            )
        )

        // 6. Ordinal reference resolution
        val ord = engine.analyzeTurn(
            userMessage = "Tell me more about the second one",
            recentMessages = listOf(
                ConversationMessage(id = 1L, sessionId = "s_eval", sender = "user", text = "Compare options", timestamp = 1L),
                ConversationMessage(id = 2L, sessionId = "s_eval", sender = "yuzin", text = "1. PostgreSQL ACID\n2. SQLite WAL embedded speed", timestamp = 2L)
            )
        )
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_ordinal_resolution",
                category = "conversation_continuity",
                passed = ord.transition == TopicTransition.ORDINAL_OR_ANAPHORA &&
                    (ord.resolvedReferent?.contains("SQLite WAL") == true),
                expectedSummary = "ORDINAL_OR_ANAPHORA -> SQLite WAL",
                actualSummary = "${ord.transition.name} -> ${ord.resolvedReferent}"
            )
        )

        // 7. English preservation despite Hindi preference
        val langEn = engine.analyzeTurn(
            userMessage = "Explain JWT verification in FastAPI endpoints.",
            preferredLanguage = "Hindi"
        )
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_multilingual_en_preserve",
                category = "multilingual",
                passed = langEn.language.effectiveLanguage == "English" &&
                    langEn.language.preservedTechnicalTerms.contains("JWT"),
                expectedSummary = "English + JWT preserved",
                actualSummary = "${langEn.language.effectiveLanguage} + ${langEn.language.preservedTechnicalTerms}"
            )
        )

        // 8. Voice filler normalization
        val voiceClean = engine.normalizeInput("  Um,   uh, explain   JSON parsing  ", fromVoice = true)
        out.add(
            ConversationIntelEvalEntry(
                id = "dev_voice_normalization",
                category = "voice_pipeline",
                passed = voiceClean == "explain JSON parsing",
                expectedSummary = "explain JSON parsing",
                actualSummary = voiceClean
            )
        )
        return out
    }

    private fun runHeldOutCases(engine: ConversationIntelligenceEngine): List<ConversationIntelEvalEntry> {
        val out = mutableListOf<ConversationIntelEvalEntry>()

        // 1. Neutral compiler failure report
        val tech = engine.analyzeTurn("Why did Gradle compile fail with HTTP 500 error in CI?")
        out.add(
            ConversationIntelEvalEntry(
                id = "held_neutral_tech_1",
                category = "neutral_false_positive_guard",
                passed = tech.emotion.primaryEmotion == EmotionCategory.NEUTRAL && !tech.emotion.isDistress,
                expectedSummary = "NEUTRAL",
                actualSummary = tech.emotion.primaryEmotion.name
            )
        )

        // 2. Manual emotion correction override
        engine.recordUserEmotionCorrection("eval_owner", "conv_h1", EmotionCategory.NEUTRAL, "Just curious")
        val corrected = engine.analyzeTurn(
            userMessage = "Why does it keep failing?",
            ownerUid = "eval_owner",
            conversationId = "conv_h1"
        )
        out.add(
            ConversationIntelEvalEntry(
                id = "held_manual_correction",
                category = "user_correction",
                passed = corrected.emotion.assessmentState == EmotionAssessmentState.USER_CORRECTED &&
                    corrected.emotion.primaryEmotion == EmotionCategory.NEUTRAL,
                expectedSummary = "USER_CORRECTED / NEUTRAL",
                actualSummary = "${corrected.emotion.assessmentState.name} / ${corrected.emotion.primaryEmotion.name}"
            )
        )

        // 3. Hinglish detection
        val hing = engine.analyzeTurn("Yaar ye Room database error samjhao please")
        out.add(
            ConversationIntelEvalEntry(
                id = "held_hinglish_detect",
                category = "multilingual",
                passed = hing.language.effectiveLanguage == "Hinglish" && hing.language.preservedTechnicalTerms.contains("Room"),
                expectedSummary = "Hinglish + Room preserved",
                actualSummary = "${hing.language.effectiveLanguage} + ${hing.language.preservedTechnicalTerms}"
            )
        )

        // 4. Ambiguity clarification check
        val amb = engine.analyzeTurn("Explain that")
        out.add(
            ConversationIntelEvalEntry(
                id = "held_ambiguity_clarify",
                category = "clarification",
                passed = amb.needsClarification && !amb.clarificationQuestion.isNullOrBlank(),
                expectedSummary = "needsClarification=true",
                actualSummary = "needsClarification=${amb.needsClarification}"
            )
        )

        // 5. Spoken output formatting strips markdown cleanly
        val spoken = engine.formatForSpokenOutput("**Step 1**: Use `StateFlow`! See [docs](https://example.com). Second sentence. Third sentence. Fourth sentence. Fifth.")
        out.add(
            ConversationIntelEvalEntry(
                id = "held_spoken_formatter",
                category = "voice_pipeline",
                passed = !spoken.contains("**") && !spoken.contains("https://") && spoken.split(". ").size <= 4,
                expectedSummary = "No markdown/URLs, concise",
                actualSummary = spoken.take(60)
            )
        )
        return out
    }
}
