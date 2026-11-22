package com.example.domain.knowledge

import com.example.data.model.ConversationMessage
import java.util.Locale

enum class ExplanationStyle(
    val label: String,
    val instruction: String
) {
    SHORTER(
        label = "Concise Summary",
        instruction = "Keep the explanation tight (2-4 clear sentences or crisp bullets) highlighting only the core essence."
    ),
    STEP_BY_STEP(
        label = "Step-by-Step Walkthrough",
        instruction = "Present concepts in numbered sequential steps so each idea builds cleanly on the previous one."
    ),
    REAL_WORLD_EXAMPLE(
        label = "Real-World Example",
        instruction = "Anchor the explanation in a relatable, concrete everyday or real-world illustration."
    ),
    PRACTICAL_APPLICATION(
        label = "Practical Application",
        instruction = "Show how the concept is actively used or applied in real decisions, engineering, or daily life."
    ),
    TEST_UNDERSTANDING(
        label = "Active Comprehension Check",
        instruction = "Include 1 focused check-for-understanding question (or short prompt for the learner to answer) at the end."
    ),
    COMPARATIVE(
        label = "Side-by-Side Comparison",
        instruction = "Contrast both concepts explicitly across mechanism, strengths, and limitations."
    ),
    HINGLISH_ADAPT(
        label = "Hinglish Delivery",
        instruction = "Explain in clear, natural conversational Hinglish using simple English technical terms where appropriate."
    ),
    HINDI_ADAPT(
        label = "Hindi Delivery",
        instruction = "Explain in clear, accessible natural Hindi (हिंदी)."
    )
}

enum class KnowledgeDepth(
    val levelName: String,
    val description: String
) {
    SIMPLE(
        levelName = "Beginner / Conceptual",
        description = "Intuitive analogies, plain language, core concept first without cognitive overload."
    ),
    DETAILED(
        levelName = "Standard / Contextual",
        description = "Comprehensive background, underlying mechanism, cause and consequence, real-world examples."
    ),
    ADVANCED(
        levelName = "Advanced / Technical",
        description = "Specialist terminology, structural nuances, governing equations or formal frameworks."
    ),
    EXPERT(
        levelName = "Expert / Academic",
        description = "Historiographical debates, competing hypotheses, experimental limits, primary literature context."
    );

    companion object {
        fun resolveStyles(query: String): Set<ExplanationStyle> {
            val lower = query.lowercase(Locale.ROOT).trim()
            val styles = mutableSetOf<ExplanationStyle>()
            if (lower.contains("make it shorter") || lower == "shorter" || lower.contains("keep it short") ||
                lower.contains("in short") || lower.contains("briefly") || lower.contains("chhota karo")
            ) {
                styles.add(ExplanationStyle.SHORTER)
            }
            if (lower.contains("step by step") || lower.contains("step-by-step") || lower.contains("teach me step")) {
                styles.add(ExplanationStyle.STEP_BY_STEP)
            }
            if (lower.contains("real-world example") || lower.contains("real world example") ||
                lower.contains("give me an example") || lower.contains("example") || lower.contains("udaaharan")
            ) {
                styles.add(ExplanationStyle.REAL_WORLD_EXAMPLE)
            }
            if (lower.contains("practical application") || lower.contains("how is it used") ||
                lower.contains("used in real life") || lower.contains("real life use")
            ) {
                styles.add(ExplanationStyle.PRACTICAL_APPLICATION)
            }
            if (lower.contains("test my understanding") || lower.contains("quiz me") || lower.contains("test me on this")) {
                styles.add(ExplanationStyle.TEST_UNDERSTANDING)
            }
            if (lower.contains("compare ") || lower.contains(" vs ") || lower.contains("versus") ||
                lower.contains("difference between")
            ) {
                styles.add(ExplanationStyle.COMPARATIVE)
            }
            if (lower.contains("in hinglish") || lower.contains("hinglish mein") || lower.contains("hinglish me")) {
                styles.add(ExplanationStyle.HINGLISH_ADAPT)
            }
            if (lower.contains("in hindi") || lower.contains("hindi mein") || lower.contains("hindi me")) {
                styles.add(ExplanationStyle.HINDI_ADAPT)
            }
            return styles
        }

        fun resolveDepth(query: String, recentMessages: List<ConversationMessage>): KnowledgeDepth {
            val current = resolveDepth(query)
            if (current != DETAILED) return current

            // Inherit requested depth only if current query is a brief adaptive style shift without depth cue
            val lower = query.lowercase(Locale.ROOT).trim()
            val isFollowUp = lower.split(Regex("\\s+")).size <= 8 && (
                lower.contains("example") || lower.contains("hinglish") || lower.contains("hindi") ||
                    lower.contains("step by step") || lower.contains("step-by-step")
                )
            if (isFollowUp) {
                val priorUser = recentMessages.lastOrNull { it.sender == "user" && it.text.isNotBlank() }?.text
                if (!priorUser.isNullOrBlank()) {
                    return resolveDepth(priorUser)
                }
            }
            return current
        }

        fun resolveDepth(query: String): KnowledgeDepth {
            val lower = query.lowercase(Locale.ROOT).trim()

            // Simple level triggers
            if ((lower.contains("simply") || lower.contains("simple") || lower.contains("like i am 5") ||
                lower.contains("like i am five") || lower.contains("like i'm 5") || lower.contains("like i'm five") ||
                lower.contains("eli5") || lower.contains("beginner") ||
                (lower.contains("basic") && !lower.contains("basic structure")) ||
                lower.contains("asan bhasha") || lower.contains("saral") || lower.contains("aasan") ||
                lower.contains("आसान") || lower.contains("सरल") || lower.contains("in short") ||
                lower.contains("shorter") || lower.contains("briefly") || lower.contains("summarize")) &&
                !lower.contains("detailed breakdown")
            ) {
                return SIMPLE
            }

            // Expert level triggers
            if (lower.contains("expert") || lower.contains("academic") || lower.contains("historiography") ||
                lower.contains("competing theories") || lower.contains("peer review") || lower.contains("peer-reviewed") ||
                lower.contains("formal proof") || lower.contains("epistemology") || lower.contains("controversy among historians") ||
                lower.contains("primary sources") || lower.contains("rigorous")
            ) {
                return EXPERT
            }

            // Advanced level triggers
            if (lower.contains("in depth") || lower.contains("deep dive") || lower.contains("advanced") ||
                lower.contains("technical") || lower.contains("detailed mechanism") || lower.contains("detailed breakdown") ||
                lower.contains("comprehensive") || lower.contains("mathematical derivation") ||
                lower.contains("first principles") || lower.contains("geopolitics of") || lower.contains("architecture of")
            ) {
                return ADVANCED
            }

            // Default: Detailed (standard thorough companion answer)
            return DETAILED
        }
    }
}
