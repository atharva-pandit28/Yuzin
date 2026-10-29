package com.example.domain.research

interface ResearchProvider {
    val providerName: String
    val isAvailable: Boolean
    suspend fun performResearch(query: String, context: String? = null): ResearchResult
}

object ResearchQueryClassifier {

    private val timeSensitiveKeywords = listOf(
        "latest", "current", "recent", "today", "yesterday", "this week", "this month", "this year",
        "2025", "2026", "news", "breaking", "version", "release", "update", "stock", "price",
        "market", "weather", "election", "regulation", "new research", "breakthrough",
        "हाल ही में", "ताज़ा", "आज", "समाचार", "नया अपडेट", "वर्तमान"
    )

    private val researchTopicKeywords = listOf(
        "research", "evidence", "study", "studies", "scientific", "clinical", "paper", "journal",
        "literature", "consensus", "proven", "mechanism", "meta-analysis", "peer-reviewed",
        "संशोधन", "प्रमाण", "वैज्ञानिक", "अध्ययन"
    )

    /**
     * Determines whether a user's question likely requires live external search/research
     * vs ordinary conceptual explanation from model knowledge.
     */
    fun shouldTriggerResearch(query: String, mode: ResearchMode): Boolean {
        return when (mode) {
            ResearchMode.OFF -> false
            ResearchMode.ALWAYS -> true
            ResearchMode.AUTO -> {
                val lower = query.lowercase().trim()
                if (lower.length < 5) return false

                val isTimeSensitive = timeSensitiveKeywords.any { lower.contains(it) }
                val isResearchOriented = researchTopicKeywords.any { lower.contains(it) }
                val hasQuestionIntent = lower.startsWith("who is") || lower.startsWith("what is the current") ||
                        lower.startsWith("what happened") || lower.startsWith("how much does")

                isTimeSensitive || (isResearchOriented && hasQuestionIntent)
            }
        }
    }
}
