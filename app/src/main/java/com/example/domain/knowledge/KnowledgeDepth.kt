package com.example.domain.knowledge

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
        fun resolveDepth(query: String): KnowledgeDepth {
            val lower = query.lowercase().trim()

            // Simple level triggers
            if ((lower.contains("simply") || lower.contains("simple") || lower.contains("like i am 5") ||
                lower.contains("like i am five") || lower.contains("like i'm 5") || lower.contains("like i'm five") ||
                lower.contains("eli5") || lower.contains("beginner") ||
                (lower.contains("basic") && !lower.contains("basic structure")) ||
                lower.contains("asan bhasha") || lower.contains("saral") || lower.contains("aasan") ||
                lower.contains("आसान") || lower.contains("सरल") || lower.contains("in short") || lower.contains("summarize")) &&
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

            // Default: Detailed (standard thorough JARVIS-caliber answer)
            return DETAILED
        }
    }
}
