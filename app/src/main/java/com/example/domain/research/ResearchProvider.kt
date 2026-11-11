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
        "prime minister", "president", "chief justice", "who is current", "current minister",
        "inflation rate", "cpi", "repo rate", "gdp growth", "gaganyaan", "artemis", "isro launch",
        "starship", "summit", "geopolitics", "ceasefire",
        "हाल ही में", "ताज़ा", "आज", "समाचार", "नया अपडेट", "वर्तमान", "वर्तमान प्रधानमंत्री", "वर्तमान राष्ट्रपति"
    )

    private val researchTopicKeywords = listOf(
        "research", "evidence", "study", "studies", "scientific", "clinical", "paper", "journal",
        "literature", "consensus", "proven", "mechanism", "mechanisms", "meta-analysis", "peer-reviewed",
        "crispr", "trial", "trials", "vaccine trial", "quantum breakthrough", "clinical trial",
        "संशोधन", "प्रमाण", "वैज्ञानिक", "अध्ययन"
    )

    private val casualExclusions = listOf(
        "how are you", "how're you", "how are u", "feeling today", "good morning", "good evening",
        "how is it going", "how's it going", "what's up", "kya haal", "kaise ho"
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

                if (casualExclusions.any { lower.contains(it) }) {
                    return false
                }

                val isTimeSensitive = timeSensitiveKeywords.any { lower.contains(it) }
                val isResearchOriented = researchTopicKeywords.any { lower.contains(it) }

                isTimeSensitive || isResearchOriented
            }
        }
    }
}
