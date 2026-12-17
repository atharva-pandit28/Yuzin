package com.example.domain.conversation

object ConversationToneAnalyzer {
    fun selectTone(emotion: EmotionAnalysisResult, isTechnicalOrFactual: Boolean): ConversationTone {
        if (emotion.isDistress) return ConversationTone.GROUNDED_SAFE
        if (emotion.assessmentState in setOf(
                EmotionAssessmentState.NEUTRAL,
                EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                EmotionAssessmentState.UNCERTAIN
            )
        ) {
            return if (isTechnicalOrFactual) ConversationTone.DIRECT_ANALYTICAL else ConversationTone.BALANCED_NATURAL
        }
        return when (emotion.primaryEmotion) {
            EmotionCategory.FRUSTRATED_ANNOYED -> ConversationTone.CALM_DEESCALATING
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.TIRED_DRAINED -> ConversationTone.WARM_SUPPORTIVE
            EmotionCategory.CONFUSED_OVERWHELMED -> ConversationTone.CONCISE_PRACTICAL
            EmotionCategory.PLAYFUL_BANTER ->
                if (isTechnicalOrFactual) ConversationTone.BALANCED_NATURAL else ConversationTone.PLAYFUL_CONVERSATIONAL
            EmotionCategory.EXCITED_POSITIVE ->
                if (isTechnicalOrFactual) ConversationTone.BALANCED_NATURAL else ConversationTone.WARM_SUPPORTIVE
            EmotionCategory.DISTRESS_CRISIS -> ConversationTone.GROUNDED_SAFE
            EmotionCategory.NEUTRAL ->
                if (isTechnicalOrFactual) ConversationTone.DIRECT_ANALYTICAL else ConversationTone.BALANCED_NATURAL
        }
    }
}

object EmpathyResponseEngine {
    fun buildEmpathyDirectives(emotion: EmotionAnalysisResult): Pair<String, List<String>> {
        if (emotion.isDistress) {
            return "high_crisis_safe" to listOf(
                "Distress safety active: respond warmly, calmly, and sincerely without humor, debate, or dismissive positivity.",
                "Never diagnose conditions or pretend to have personal human emotions; gently encourage trusted people or support lifelines (988 in US, 112 / Vandrevala Foundation / KIRAN in India) when severe pain is expressed."
            )
        }
        if (emotion.correctedByUser) {
            return "light" to listOf(
                "The user clarified how they feel—accept their framing smoothly without defending earlier assumptions."
            )
        }
        if (emotion.assessmentState in setOf(
                EmotionAssessmentState.NEUTRAL,
                EmotionAssessmentState.UNCERTAIN,
                EmotionAssessmentState.INSUFFICIENT_CONTEXT
            )
        ) {
            return "none" to emptyList()
        }
        return when (emotion.primaryEmotion) {
            EmotionCategory.FRUSTRATED_ANNOYED -> "moderate" to listOf(
                "Acknowledge the frustration briefly without lecturing, suspend banter, and offer the clearest practical step."
            )
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.TIRED_DRAINED -> "moderate" to listOf(
                "Acknowledge the difficulty or fatigue with grounded warmth first; avoid overwhelming checklists or forced silver linings."
            )
            EmotionCategory.CONFUSED_OVERWHELMED -> "light" to listOf(
                "Reassure briefly without condescension and provide one clear intuition or concrete example first."
            )
            EmotionCategory.EXCITED_POSITIVE -> "light" to listOf(
                "Celebrate warmly in a grounded way without claiming personal human emotions."
            )
            else -> "none" to emptyList()
        }
    }
}

object ResponseStyleAdapter {
    fun buildPlan(
        emotion: EmotionAnalysisResult,
        isTechnicalOrFactual: Boolean,
        spokenOptimized: Boolean = false,
        conciseRequested: Boolean = false
    ): ResponseStylePlan {
        val tone = ConversationToneAnalyzer.selectTone(emotion, isTechnicalOrFactual)
        val (empathyLevel, empathyDirectives) = EmpathyResponseEngine.buildEmpathyDirectives(emotion)

        val humorAllowed = !emotion.isDistress &&
            !isTechnicalOrFactual &&
            emotion.primaryEmotion !in setOf(
                EmotionCategory.SAD_DISAPPOINTED,
                EmotionCategory.FRUSTRATED_ANNOYED,
                EmotionCategory.ANXIOUS_STRESSED,
                EmotionCategory.TIRED_DRAINED
            )

        val debateAllowed = !emotion.isDistress &&
            emotion.primaryEmotion !in setOf(
                EmotionCategory.SAD_DISAPPOINTED,
                EmotionCategory.ANXIOUS_STRESSED,
                EmotionCategory.TIRED_DRAINED
            )

        val pacing = when {
            emotion.isDistress || emotion.primaryEmotion in setOf(
                EmotionCategory.CONFUSED_OVERWHELMED,
                EmotionCategory.TIRED_DRAINED
            ) -> "gentle_step_by_step"
            spokenOptimized || conciseRequested -> "concise"
            else -> "balanced"
        }

        val directives = empathyDirectives.toMutableList()
        if (spokenOptimized) {
            directives.add(
                "Voice-output style: keep phrasing crisp, conversational, and free of markdown asterisks, URLs, or brackets."
            )
        }

        val maxSentences = when {
            spokenOptimized -> 4
            conciseRequested -> 5
            else -> null
        }

        return ResponseStylePlan(
            recommendedTone = tone,
            empathyLevel = empathyLevel,
            pacing = pacing,
            humorAllowed = humorAllowed,
            debateAllowed = debateAllowed,
            spokenOptimized = spokenOptimized,
            maxSuggestedSentences = maxSentences,
            directives = directives
        )
    }
}
