package com.example.domain.specialized

import java.util.Locale

/**
 * Deterministic multi-domain task classifier & adaptive reasoning-depth policy.
 * Supports English, Hindi (Devanagari/romanized), and Hinglish cues.
 * Bounded multi-domain composition prevents unbounded fan-out.
 */
object DomainClassifierAndPolicy {

    const val MAX_COMPOSED_DOMAINS = 4

    private val DOMAIN_KEYWORDS: Map<SpecializedDomain, List<String>> = mapOf(
        SpecializedDomain.PROGRAMMING_ENGINEERING to listOf(
            "code", "coding", "programming", "software", "recursion", "kotlin", "python", "java",
            "javascript", "typescript", "sql", "gradle",
            "debug", "bug", "error", "exception", "stacktrace", "traceback", "refactor",
            "architecture", "api", "endpoint", "unit test", "testing", "compile", "coroutine",
            "algorithm", "git", "security", "vulnerability", "injection", "function", "class ", "```"
        ),
        SpecializedDomain.MATH_LOGIC to listOf(
            "calculate", "calculation", "math", "equation", "formula", "solve", "integral",
            "derivative", "probability", "statistics", "percent", "percentage", "ratio",
            "margin", "roi", "unit convert", "convert ", "logical", "proof", "sum", "average",
            "financial", "budget", "revenue", "profit", "cost", "hisab", "ganit", "calculate karo"
        ),
        SpecializedDomain.RESEARCH_EVIDENCE to listOf(
            "research", "market research", "source", "sources", "citation", "evidence",
            "latest", "current", "recent", "news", "verify", "fact check", "study", "studies",
            "compare sources", "contradiction", "according to", "survey", "benchmark", "2025", "2026"
        ),
        SpecializedDomain.SCIENCE_TECHNICAL to listOf(
            "physics", "chemistry", "biology", "quantum", "thermodynamics", "relativity",
            "molecule", "atom", "circuit", "energy", "solar", "battery", "genetics", "climate",
            "scientific", "hypothesis", "experiment", "astronomy", "orbit", "engineering"
        ),
        SpecializedDomain.WRITING_COMMUNICATION to listOf(
            "write", "draft", "email", "letter", "essay", "rewrite", "edit", "proofread",
            "tone", "formal", "casual", "polish", "translate", "translation", "summarize",
            "summary", "message", "speech", "blog", "article", "likho", "hindi", "hinglish"
        ),
        SpecializedDomain.EDUCATION_TUTORING to listOf(
            "teach", "tutor", "explain like", "eli5", "learn", "lesson", "quiz", "practice",
            "exercise", "homework", "exam", "study guide", "flashcard", "concept", "beginner",
            "samjhao", "seekhna", "padhai", "step by step"
        ),
        SpecializedDomain.PLANNING_PRODUCTIVITY to listOf(
            "plan", "schedule", "roadmap", "timeline", "task", "tasks", "todo", "to-do",
            "checklist", "prioritize", "priority", "milestone", "deadline", "goal", "organize",
            "productivity", "routine", "day plan", "yojana", "reminder", "alarm"
        ),
        SpecializedDomain.BUSINESS_DECISION to listOf(
            "business plan", "business", "strategy", "pricing", "market", "competitor",
            "startup", "pitch", "swot", "decision", "trade-off", "tradeoff", "risk analysis",
            "forecast", "monetize", "revenue model", "unit economics", "stakeholder", "enterprise"
        ),
        SpecializedDomain.CREATIVE_BRAINSTORMING to listOf(
            "brainstorm", "creative", "idea", "ideas", "story", "poem", "slogan", "tagline",
            "name ideas", "concept art", "plot", "character", "imagine", "invent", "kahani"
        ),
        SpecializedDomain.PERSONAL_ASSISTANCE to listOf(
            "remind me", "my tasks", "my goals", "my schedule", "what should i do",
            "help me decide", "remember that", "my preferences", "mera", "mujhe yaad"
        ),
        SpecializedDomain.DOCUMENT_QA to listOf(
            "from my notes", "based on my notes", "in my documents", "from my pdf",
            "in my library", "my uploaded", "document analysis", "uploaded file",
            "saved notes", "knowledge library", "what do my sources say"
        )
    )

    private val ARITHMETIC_EXPR_REGEX = Regex("""\b\d+(?:\.\d+)?\s*[+\-*/^]\s*\d+(?:\.\d+)?\b""")

    private val HIGH_IMPACT_MARKERS = listOf(
        "business plan", "medical", "legal", "investment", "financial decision",
        "contract", "security audit", "production migration", "architecture decision"
    )

    private val DEVA_REGEX = Regex("""[\u0900-\u097F]""")
    private val HINGLISH_MARKERS = setOf(
        "karo", "mera", "meri", "mujhe", "samjhao", "likho", "kya", "kaise", "hai", "hain",
        "aur", "nahi", "haan", "yojana", "hisab", "padhai", "seekhna"
    )

    fun classify(query: String, hasRetrievedDocs: Boolean = false): DomainClassificationResult {
        val raw = query.trim()
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.isBlank()) {
            return DomainClassificationResult(
                primaryDomain = SpecializedDomain.GENERAL_EVERYDAY,
                secondaryDomains = emptyList(),
                matchedSignalsByDomain = emptyMap(),
                confidence = 0.25f,
                isMultiDomain = false,
                needsExternalResearch = false,
                languageHint = "English"
            )
        }

        val scores = linkedMapOf<SpecializedDomain, Int>()
        val matchedSignals = linkedMapOf<SpecializedDomain, List<String>>()

        for ((domain, keywords) in DOMAIN_KEYWORDS) {
            val hits = keywords.filter { kw ->
                if (kw.contains(" ") || kw == "```") lower.contains(kw)
                else Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(lower)
            }
            if (hits.isNotEmpty()) {
                val bonus = hits.sumOf { if (it.contains(" ")) 2 else 1 }
                scores[domain] = bonus
                matchedSignals[domain] = hits.distinct()
            }
        }

        if (ARITHMETIC_EXPR_REGEX.containsMatchIn(raw)) {
            scores[SpecializedDomain.MATH_LOGIC] = (scores[SpecializedDomain.MATH_LOGIC] ?: 0) + 2
            val prev = matchedSignals[SpecializedDomain.MATH_LOGIC].orEmpty()
            matchedSignals[SpecializedDomain.MATH_LOGIC] = (prev + "arithmetic_expression").distinct()
        }

        if (hasRetrievedDocs) {
            scores[SpecializedDomain.DOCUMENT_QA] = (scores[SpecializedDomain.DOCUMENT_QA] ?: 0) + 1
        }

        // Special composite boost: business plan requests explicitly imply structured writing
        if (lower.contains("business plan") && SpecializedDomain.WRITING_COMMUNICATION !in scores) {
            scores[SpecializedDomain.WRITING_COMMUNICATION] = 1
            matchedSignals[SpecializedDomain.WRITING_COMMUNICATION] = listOf("structured_plan_output")
        }

        val ordered = scores.entries
            .sortedWith(compareByDescending<Map.Entry<SpecializedDomain, Int>> { it.value }.thenBy { it.key.ordinal })
            .map { it.key }

        val primary = ordered.firstOrNull() ?: SpecializedDomain.GENERAL_EVERYDAY
        val secondary = ordered.drop(1).take(MAX_COMPOSED_DOMAINS - 1)
        val topScore = scores[primary] ?: 0
        val confidence = when {
            topScore >= 4 -> 0.90f
            topScore == 3 -> 0.80f
            topScore == 2 -> 0.68f
            topScore == 1 -> 0.55f
            else -> 0.40f
        }

        val needsResearch = SpecializedDomain.RESEARCH_EVIDENCE in ordered ||
            listOf("latest", "current", "today", "recent", "market research", "2026", "news").any { lower.contains(it) }

        val languageHint = when {
            DEVA_REGEX.containsMatchIn(raw) -> "Hindi"
            lower.split(Regex("[^a-z]+")).any { it in HINGLISH_MARKERS } -> "Hinglish"
            else -> "English"
        }

        return DomainClassificationResult(
            primaryDomain = primary,
            secondaryDomains = secondary,
            matchedSignalsByDomain = matchedSignals,
            confidence = confidence,
            isMultiDomain = secondary.isNotEmpty(),
            needsExternalResearch = needsResearch,
            languageHint = languageHint
        )
    }

    fun selectReasoningPolicy(
        query: String,
        classification: DomainClassificationResult
    ): ReasoningPolicyDecision {
        val lower = query.trim().lowercase(Locale.ROOT)
        val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val domainCount = 1 + classification.secondaryDomains.size
        val isHighImpact = HIGH_IMPACT_MARKERS.any { lower.contains(it) }

        val depth = when {
            isHighImpact -> ReasoningDepthLevel.HIGH_IMPACT_DECISION
            classification.needsExternalResearch && (domainCount >= 2 || wordCount >= 12) -> ReasoningDepthLevel.RESEARCH_HEAVY
            classification.primaryDomain == SpecializedDomain.PROGRAMMING_ENGINEERING && (wordCount >= 10 || lower.contains("architecture") || lower.contains("security")) ->
                ReasoningDepthLevel.DEEP_TECHNICAL
            domainCount >= 2 || wordCount >= 18 -> ReasoningDepthLevel.ANALYTICAL
            wordCount <= 5 && classification.primaryDomain == SpecializedDomain.GENERAL_EVERYDAY ->
                ReasoningDepthLevel.CONVERSATIONAL
            else -> ReasoningDepthLevel.INFORMATIONAL
        }

        val rationale = when (depth) {
            ReasoningDepthLevel.CONVERSATIONAL -> "Short everyday prompt; keep response crisp and natural without unnecessary overhead."
            ReasoningDepthLevel.INFORMATIONAL -> "Single-focus informational task; use clear structured explanation with bounded context."
            ReasoningDepthLevel.ANALYTICAL -> "Multi-domain or multi-step prompt ($domainCount domain(s)); decompose steps and check assumptions."
            ReasoningDepthLevel.DEEP_TECHNICAL -> "Complex engineering/security task; evaluate architecture, edge cases, tests, and unverified execution limits."
            ReasoningDepthLevel.RESEARCH_HEAVY -> "Evidence-seeking task; integrate Knowledge Library & Research adapters and flag unsupported claims."
            ReasoningDepthLevel.HIGH_IMPACT_DECISION -> "High-impact decision domain; surface assumptions, trade-offs, risks, and explicit verification caveats."
        }

        return ReasoningPolicyDecision(
            depthLevel = depth,
            maxComposedDomains = depth.maxComposedDomains,
            maxContextSnippets = depth.maxContextSnippets,
            budgetMillis = depth.budgetMillis,
            requireAssumptionCheck = depth in setOf(
                ReasoningDepthLevel.ANALYTICAL,
                ReasoningDepthLevel.DEEP_TECHNICAL,
                ReasoningDepthLevel.RESEARCH_HEAVY,
                ReasoningDepthLevel.HIGH_IMPACT_DECISION
            ),
            requireAlternativeConsideration = depth in setOf(
                ReasoningDepthLevel.ANALYTICAL,
                ReasoningDepthLevel.HIGH_IMPACT_DECISION
            ),
            requireResultVerification = classification.primaryDomain in setOf(
                SpecializedDomain.MATH_LOGIC,
                SpecializedDomain.RESEARCH_EVIDENCE,
                SpecializedDomain.DOCUMENT_QA
            ) || depth == ReasoningDepthLevel.HIGH_IMPACT_DECISION,
            rationaleSummary = rationale
        )
    }
}
