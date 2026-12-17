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
        "starship", "summit", "geopolitics", "ceasefire", "score", "match",
        "protest", "protests", "cjp", "demonstration", "agitation", "strike", "boycott",
        "rally", "march", "verdict", "supreme court", "high court", "court ruling", "bill passed",
        "parliament", "cabinet", "ordinance", "amendment", "scandal", "controversy",
        "crisis", "incident", "clash", "policy", "sanctions", "budget", "announcement",
        "andolan", "pradarshan", "dharna",
        "हाल ही में", "ताज़ा", "आज", "समाचार", "नया अपडेट", "वर्तमान", "वर्तमान प्रधानमंत्री",
        "वर्तमान राष्ट्रपति", "प्रदर्शन", "आंदोलन", "सुप्रीम कोर्ट"
    )

    private val researchTopicKeywords = listOf(
        "research", "evidence", "study", "studies", "scientific", "clinical", "paper", "journal",
        "literature", "consensus", "proven", "mechanism", "mechanisms", "meta-analysis", "peer-reviewed",
        "crispr trial", "trial", "trials", "vaccine trial", "quantum breakthrough", "clinical trial",
        "verify", "fact check", "documentation", "official docs",
        "revenue", "valuation", "benchmark score",
        "संशोधन", "प्रमाण", "वैज्ञानिक", "अध्ययन"
    )

    private val casualExclusions = listOf(
        "how are you", "how're you", "how are u", "feeling today", "feeling tired",
        "good morning", "good evening", "good night", "how is it going", "how's it going",
        "what's up", "kya haal", "kaise ho", "kam kar raha", "kaam kar raha", "just chilling",
        "nothing much", "what do you think about this"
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

                val isTimeSensitive = timeSensitiveKeywords.any { keyword ->
                    if (keyword.all { it.isLetterOrDigit() } && keyword.length <= 4) {
                        Regex("""\b${Regex.escape(keyword)}\b""").containsMatchIn(lower)
                    } else {
                        lower.contains(keyword)
                    }
                }
                val isResearchOriented = researchTopicKeywords.any { lower.contains(it) }

                isTimeSensitive || isResearchOriented
            }
        }
    }
}
