package com.example.domain.research

import com.example.data.model.ConversationMessage
import com.example.domain.ai.AiTaskCategory
import java.util.Locale

enum class ResearchDomain(val label: String) {
    CURRENT_AFFAIRS("Current Affairs"),
    POLITICS_POLICY("Politics & Public Policy"),
    LEGAL_CIVIC("Legal & Judicial Developments"),
    SCIENCE_TECH("Science & Technology"),
    BUSINESS_ECONOMICS("Business & Economics"),
    PRODUCT_COMPARISON("Product & Service Comparison"),
    HISTORICAL("Historical Research"),
    ACADEMIC("Academic Research"),
    HEALTH_MEDICAL("Health & Medical Education"),
    DOCUMENT_CONTEXT("Source / Document Analysis"),
    GENERAL_STATIC("General Conceptual Knowledge")
}

enum class RetrievalStrategy {
    MODEL_KNOWLEDGE_ONLY,
    SINGLE_SEARCH_CURRENT,
    MULTI_SOURCE_DEEP,
    DOCUMENT_GROUNDED,
    FOLLOWUP_REUSE_PRIOR_SOURCES
}

data class ResearchPlan(
    val domain: ResearchDomain,
    val strategy: RetrievalStrategy,
    val shouldTriggerSearch: Boolean,
    val requireMultipleSources: Boolean = false,
    val isTimeSensitive: Boolean = false,
    val preferPrimaryAuthority: Boolean = false,
    val isFollowUpOnPriorResearch: Boolean = false,
    val priorSourcesAvailable: List<ResearchSource> = emptyList(),
    val subQuestions: List<String> = emptyList(),
    val reason: String = ""
)

/**
 * Plans how Yuzin should investigate a query across 10+ specialized knowledge domains,
 * balancing evidence depth, multi-source verification, follow-up continuity, and search efficiency.
 */
object ResearchPlanner {

    private val freshUpdateMarkers = listOf(
        "latest", "update", "updated", "new development", "what happened after", "today",
        "currently", "recent", "2025", "2026", "now", "more sources", "verify again"
    )

    private val followUpMarkers = listOf(
        "those sources", "that source", "that report", "the report", "that study", "the study",
        "that article", "the article", "from that", "second point", "first point",
        "what did they say", "summarize that", "explain that part", "elaborate on that",
        "more detail on", "what about the second", "why did that happen", "tell me more",
        "go deeper on that", "what does it mean", "iske baare mein", "aur batao",
        "ispar aur", "samjhao isko"
    )

    private val cjpAndCivicKeywords = listOf(
        "cjp", "chief justice", "supreme court", "high court", "verdict", "judgement",
        "judgment", "bench", "petition", "pil", "bail", "hearing", "tribunal",
        "constitution", "ordinance", "bill passed", "parliament", "legislation",
        "statute", "law", "legal", "court ruling", "protest", "demonstration", "agitation",
        "strike", "rally", "bar council", "judicial", "dharna", "andolan"
    )

    private val politicsPolicyKeywords = listOf(
        "election", "government", "cabinet", "minister", "prime minister", "president",
        "policy", "regulation", "sanctions", "geopolitics", "diplomacy", "ceasefire",
        "summit", "treaty", "manifesto", "budget", "public policy", "subsidy", "tax bill"
    )

    private val healthMedicalKeywords = listOf(
        "symptom", "symptoms", "treatment", "medication", "vaccine", "clinical trial",
        "disease", "diagnosis", "therapy", "side effect", "side effects", "dosage",
        "who guideline", "icmr", "cdc", "fda approval", "medical", "health", "diabetes",
        "hypertension", "infection", "cancer", "antibiotic"
    )

    private val businessEconomicsKeywords = listOf(
        "inflation", "cpi", "gdp", "repo rate", "rbi", "federal reserve", "interest rate",
        "stock", "market", "earnings", "ipo", "acquisition", "merger", "recession",
        "fiscal", "monetary policy", "tariff", "trade deficit", "startup funding"
    )

    private val productComparisonKeywords = listOf(
        "compare ", " vs ", "versus", "which is better", "which should i buy",
        "best phone", "best laptop", "best camera", "pricing", "subscription plan",
        "benchmark", "battery life comparison", "pros and cons of buying"
    )

    private val scienceTechKeywords = listOf(
        "quantum", "fusion", "crispr", "isro", "nasa", "artemis", "gaganyaan", "starship",
        "ai model", "llm", "benchmark", "release notes", "sdk", "kotlin", "android 1",
        "semiconductor", "battery chemistry", "solid-state", "breakthrough", "physics",
        "biology", "climate"
    )

    private val historicalKeywords = listOf(
        "world war", "empire", "dynasty", "ancient", "medieval", "19th century", "18th century",
        "history of", "historical", "civilisation", "civilization", "revolution of",
        "treaty of", "indus valley", "maurya", "maratha"
    )

    private val academicKeywords = listOf(
        "research paper", "literature review", "meta-analysis", "peer-reviewed", "study",
        "studies", "journal", "citation", "evidence for", "scientific consensus",
        "methodology", "hypothesis", "empirical"
    )

    private val staticConceptualPrefixes = listOf(
        "what is ", "define ", "explain ", "how does ", "why is the sky",
        "meaning of ", "formula for "
    )

    fun plan(
        query: String,
        mode: ResearchMode = ResearchMode.AUTO,
        recentMessages: List<ConversationMessage> = emptyList(),
        taskCategory: AiTaskCategory? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): ResearchPlan {
        val trimmed = query.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }

        val priorVerifiedSources = extractRecentVerifiedSources(recentMessages)
        val priorUserQueries = recentMessages.filter { it.sender == "user" }.takeLast(3)

        // 0. Mode OFF strictly disables external retrieval
        if (mode == ResearchMode.OFF) {
            return ResearchPlan(
                domain = detectDomain(lower, taskCategory),
                strategy = if (taskCategory == AiTaskCategory.DOCUMENT_ANALYSIS) {
                    RetrievalStrategy.DOCUMENT_GROUNDED
                } else {
                    RetrievalStrategy.MODEL_KNOWLEDGE_ONLY
                },
                shouldTriggerSearch = false,
                priorSourcesAvailable = priorVerifiedSources,
                reason = "ResearchMode.OFF enforces internal model reasoning only"
            )
        }

        // 1. Document analysis of supplied text should stay document-grounded unless explicit external verification is requested
        if (taskCategory == AiTaskCategory.DOCUMENT_ANALYSIS && mode != ResearchMode.ALWAYS &&
            !lower.contains("verify") && !lower.contains("fact check") && !lower.contains("latest")
        ) {
            return ResearchPlan(
                domain = ResearchDomain.DOCUMENT_CONTEXT,
                strategy = RetrievalStrategy.DOCUMENT_GROUNDED,
                shouldTriggerSearch = false,
                priorSourcesAvailable = priorVerifiedSources,
                reason = "Analyze user-supplied passage without superfluous web searches"
            )
        }

        // 2. Avoid unnecessary searches on greetings, coding, math, or device actions in AUTO mode
        if (mode == ResearchMode.AUTO && taskCategory in setOf(
                AiTaskCategory.ANDROID_ACTION,
                AiTaskCategory.CASUAL_CHAT,
                AiTaskCategory.MATHEMATICS,
                AiTaskCategory.PERSONAL_MEMORY
            ) && !ResearchQueryClassifier.shouldTriggerResearch(trimmed, mode)
        ) {
            // Check if a short conversational follow-up actually refers to prior verified research
            val isFollowUp = priorVerifiedSources.isNotEmpty() &&
                (followUpMarkers.any { lower.contains(it) } ||
                    (wordCount <= 6 && (lower.contains("why") || lower.contains("source") || lower.contains("that") || lower.contains("it"))))
            if (isFollowUp) {
                val asksForFreshUpdate = freshUpdateMarkers.any { lower.contains(it) }
                return ResearchPlan(
                    domain = inferPriorDomain(priorUserQueries, lower, taskCategory),
                    strategy = if (asksForFreshUpdate) RetrievalStrategy.SINGLE_SEARCH_CURRENT else RetrievalStrategy.FOLLOWUP_REUSE_PRIOR_SOURCES,
                    shouldTriggerSearch = asksForFreshUpdate,
                    requireMultipleSources = asksForFreshUpdate,
                    isTimeSensitive = asksForFreshUpdate,
                    preferPrimaryAuthority = true,
                    isFollowUpOnPriorResearch = true,
                    priorSourcesAvailable = priorVerifiedSources,
                    reason = if (asksForFreshUpdate) {
                        "Follow-up requested fresh updates beyond prior sources"
                    } else {
                        "Follow-up answerable from already-verified session sources"
                    }
                )
            }

            return ResearchPlan(
                domain = ResearchDomain.GENERAL_STATIC,
                strategy = RetrievalStrategy.MODEL_KNOWLEDGE_ONLY,
                shouldTriggerSearch = false,
                reason = "Non-research task (${taskCategory?.name}) stays local/parametric"
            )
        }

        val domain = detectDomain(lower, taskCategory)
        val classifierTriggers = ResearchQueryClassifier.shouldTriggerResearch(trimmed, mode)
        val isMultiPart = detectMultiPartComplexity(trimmed, lower, wordCount)
        val isFollowUp = priorVerifiedSources.isNotEmpty() && followUpMarkers.any { lower.contains(it) }
        val asksForFreshUpdate = freshUpdateMarkers.any { lower.contains(it) }

        // 3. Follow-up continuity over prior verified research sources
        if (isFollowUp && !asksForFreshUpdate && mode == ResearchMode.AUTO) {
            return ResearchPlan(
                domain = domain,
                strategy = RetrievalStrategy.FOLLOWUP_REUSE_PRIOR_SOURCES,
                shouldTriggerSearch = false,
                requireMultipleSources = false,
                isTimeSensitive = false,
                preferPrimaryAuthority = true,
                isFollowUpOnPriorResearch = true,
                priorSourcesAvailable = priorVerifiedSources,
                reason = "Follow-up reuses ${priorVerifiedSources.size} prior verified session source(s)"
            )
        }

        // 4. Domain-aware planning: decide whether search is actually needed in AUTO
        val domainNeedsVerification = when (domain) {
            ResearchDomain.CURRENT_AFFAIRS,
            ResearchDomain.POLITICS_POLICY,
            ResearchDomain.LEGAL_CIVIC -> true

            ResearchDomain.PRODUCT_COMPARISON ->
                lower.contains("2025") || lower.contains("2026") || lower.contains("latest") ||
                    lower.contains("price") || lower.contains("new ") || classifierTriggers

            ResearchDomain.BUSINESS_ECONOMICS ->
                lower.contains("current") || lower.contains("rate") || lower.contains("latest") ||
                    lower.contains("2025") || lower.contains("2026") || lower.contains("stock") ||
                    lower.contains("market") || lower.contains("budget") || classifierTriggers

            ResearchDomain.HEALTH_MEDICAL ->
                lower.contains("latest") || lower.contains("guideline") || lower.contains("trial") ||
                    lower.contains("study") || lower.contains("evidence") || lower.contains("fda") ||
                    lower.contains("who") || classifierTriggers

            ResearchDomain.ACADEMIC -> true
            ResearchDomain.SCIENCE_TECH -> classifierTriggers || isMultiPart && lower.contains("research")
            ResearchDomain.HISTORICAL -> lower.contains("recent discovery") || lower.contains("new evidence") || mode == ResearchMode.ALWAYS
            ResearchDomain.DOCUMENT_CONTEXT -> mode == ResearchMode.ALWAYS
            ResearchDomain.GENERAL_STATIC -> mode == ResearchMode.ALWAYS || classifierTriggers
        }

        // Avoid needless searches for purely static textbook prompts in AUTO (e.g. "What is photosynthesis?")
        val looksPurelyTextbookStatic = mode == ResearchMode.AUTO &&
            domain in setOf(ResearchDomain.SCIENCE_TECH, ResearchDomain.HISTORICAL, ResearchDomain.GENERAL_STATIC) &&
            !classifierTriggers &&
            staticConceptualPrefixes.any { lower.startsWith(it) } &&
            wordCount <= 10

        val shouldSearch = when {
            mode == ResearchMode.ALWAYS -> true
            looksPurelyTextbookStatic -> false
            else -> classifierTriggers || domainNeedsVerification
        }

        if (!shouldSearch) {
            return ResearchPlan(
                domain = domain,
                strategy = RetrievalStrategy.MODEL_KNOWLEDGE_ONLY,
                shouldTriggerSearch = false,
                priorSourcesAvailable = priorVerifiedSources,
                reason = "Static/conceptual query answerable reliably from internal model knowledge"
            )
        }

        val multiSourceRequired = isMultiPart ||
            domain in setOf(
                ResearchDomain.POLITICS_POLICY,
                ResearchDomain.LEGAL_CIVIC,
                ResearchDomain.ACADEMIC,
                ResearchDomain.HEALTH_MEDICAL,
                ResearchDomain.PRODUCT_COMPARISON
            ) ||
            taskCategory == AiTaskCategory.DEEP_RESEARCH

        val isTimeSensitive = domain in setOf(
            ResearchDomain.CURRENT_AFFAIRS,
            ResearchDomain.POLITICS_POLICY,
            ResearchDomain.LEGAL_CIVIC,
            ResearchDomain.BUSINESS_ECONOMICS
        ) || freshUpdateMarkers.any { lower.contains(it) }

        val preferPrimary = domain in setOf(
            ResearchDomain.LEGAL_CIVIC,
            ResearchDomain.POLITICS_POLICY,
            ResearchDomain.HEALTH_MEDICAL,
            ResearchDomain.ACADEMIC,
            ResearchDomain.SCIENCE_TECH
        )

        val strategy = if (multiSourceRequired) {
            RetrievalStrategy.MULTI_SOURCE_DEEP
        } else {
            RetrievalStrategy.SINGLE_SEARCH_CURRENT
        }

        return ResearchPlan(
            domain = domain,
            strategy = strategy,
            shouldTriggerSearch = true,
            requireMultipleSources = multiSourceRequired,
            isTimeSensitive = isTimeSensitive,
            preferPrimaryAuthority = preferPrimary,
            isFollowUpOnPriorResearch = isFollowUp,
            priorSourcesAvailable = priorVerifiedSources,
            subQuestions = decomposeSubQuestions(trimmed, isMultiPart),
            reason = "Planned ${strategy.name} for ${domain.label}"
        )
    }

    fun detectDomain(lowerQuery: String, taskCategory: AiTaskCategory? = null): ResearchDomain {
        if (taskCategory == AiTaskCategory.DOCUMENT_ANALYSIS) return ResearchDomain.DOCUMENT_CONTEXT
        return when {
            cjpAndCivicKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.LEGAL_CIVIC
            politicsPolicyKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.POLITICS_POLICY
            healthMedicalKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.HEALTH_MEDICAL
            productComparisonKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.PRODUCT_COMPARISON
            businessEconomicsKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.BUSINESS_ECONOMICS
            academicKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.ACADEMIC
            historicalKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.HISTORICAL
            scienceTechKeywords.any { lowerQuery.contains(it) } -> ResearchDomain.SCIENCE_TECH
            ResearchQueryClassifier.shouldTriggerResearch(lowerQuery, ResearchMode.AUTO) -> ResearchDomain.CURRENT_AFFAIRS
            else -> ResearchDomain.GENERAL_STATIC
        }
    }

    fun extractRecentVerifiedSources(recentMessages: List<ConversationMessage>): List<ResearchSource> {
        val collected = mutableListOf<ResearchSource>()
        val seenUrls = mutableSetOf<String>()
        for (msg in recentMessages.asReversed()) {
            if (msg.sender != "user" && msg.isResearched && msg.researchSourcesJson.isNotBlank()) {
                val parsed = ResearchSource.fromJsonArray(msg.researchSourcesJson)
                for (src in parsed) {
                    val norm = SourceEvaluationEngine.normalizeUrl(src.url).lowercase(Locale.ROOT)
                    if (SourceEvaluationEngine.validateUrl(src.url, rejectPlaceholders = true) && seenUrls.add(norm)) {
                        collected.add(src)
                    }
                }
                if (collected.size >= 6) break
            }
        }
        return collected.take(6)
    }

    private fun inferPriorDomain(
        priorUserQueries: List<ConversationMessage>,
        currentLower: String,
        taskCategory: AiTaskCategory?
    ): ResearchDomain {
        val combined = (priorUserQueries.joinToString(" ") { it.text.lowercase(Locale.ROOT) } + " " + currentLower).trim()
        return detectDomain(combined, taskCategory)
    }

    private fun detectMultiPartComplexity(trimmed: String, lower: String, wordCount: Int): Boolean {
        val questionMarks = trimmed.count { it == '?' }
        val hasMultiClauses = lower.contains(" and how ") || lower.contains(" and why ") ||
            lower.contains(" as well as ") || lower.contains(" compare ") ||
            lower.contains(" pros and cons") || lower.contains(" multiple ") ||
            lower.contains(" deep dive") || lower.contains(" comprehensive")
        return questionMarks >= 2 || hasMultiClauses || wordCount >= 20
    }

    private fun decomposeSubQuestions(query: String, isMultiPart: Boolean): List<String> {
        if (!isMultiPart) return listOf(query)
        val parts = query.split(Regex("""[?;]\s*|\band\s+(?=(?:what|how|why|who|when|which)\b)""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 8 }
            .distinct()
        return if (parts.size >= 2) parts.take(4) else listOf(query)
    }
}
