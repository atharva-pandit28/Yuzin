package com.example.domain.research

import com.example.domain.ai.GeminiApiService

class ResearchCoordinator(
    private val geminiApiService: GeminiApiService,
    private val externalProvider: ResearchProvider? = null
) {

    val isSearchAvailable: Boolean
        get() = (externalProvider != null && externalProvider.isAvailable) || geminiApiService.hasValidApiKey()

    suspend fun performResearch(
        query: String,
        mode: ResearchMode = ResearchMode.AUTO
    ): ResearchResult {
        val plan = ResearchPlanner.plan(query = query, mode = mode)
        if (!plan.shouldTriggerSearch && mode != ResearchMode.ALWAYS) {
            return ResearchResult.empty(query)
        }

        // 1. Try external provider if registered and verify returned sources strictly
        if (externalProvider != null && externalProvider.isAvailable) {
            val result = externalProvider.performResearch(query)
            if (result.status == ResearchStatus.VERIFIED) {
                val report = SourceEvaluationEngine.evaluate(
                    rawSources = result.sources,
                    replyText = result.rawSummary,
                    isTimeSensitive = plan.isTimeSensitive,
                    requiresMultipleSources = plan.requireMultipleSources
                )
                return if (report.verified) {
                    result.copy(
                        status = ResearchStatus.VERIFIED,
                        sources = report.vettedSources,
                        verificationReport = report
                    )
                } else {
                    result.copy(
                        status = ResearchStatus.NO_RESULTS,
                        sources = emptyList(),
                        isLiveSearch = true,
                        errorMessage = "Retrieved links failed citation hygiene validation.",
                        verificationReport = report
                    )
                }
            }
            if (result.status == ResearchStatus.ERROR || result.status == ResearchStatus.NO_RESULTS) {
                return result
            }
        }

        // 2. Execute genuine live grounded Gemini search rather than returning an ungrounded VERIFIED stub
        if (geminiApiService.hasValidApiKey()) {
            val diagResult = geminiApiService.generateContentWithDiagnostics(
                systemInstruction = "Provide factual, neutral, source-grounded findings for this research query.",
                conversationHistory = emptyList(),
                userMessage = query,
                enableSearch = true
            )
            if (!diagResult.isSuccess) {
                return ResearchResult(
                    query = query,
                    status = ResearchStatus.ERROR,
                    sources = emptyList(),
                    errorMessage = diagResult.diagnostic.userFriendlyReason(),
                    isLiveSearch = false
                )
            }
            if (!diagResult.searchToolSucceeded) {
                return ResearchResult.unavailable(
                    query = query,
                    reason = "Live Google Search grounding was unavailable for this request (${diagResult.diagnostic.userFriendlyReason()})."
                )
            }
            val report = SourceEvaluationEngine.evaluate(
                rawSources = diagResult.sources,
                replyText = diagResult.text.orEmpty(),
                isTimeSensitive = plan.isTimeSensitive,
                requiresMultipleSources = plan.requireMultipleSources
            )
            return if (report.verified) {
                ResearchResult(
                    query = query,
                    status = ResearchStatus.VERIFIED,
                    sources = report.vettedSources,
                    rawSummary = diagResult.text.orEmpty(),
                    isLiveSearch = true,
                    verificationReport = report
                )
            } else {
                ResearchResult(
                    query = query,
                    status = ResearchStatus.NO_RESULTS,
                    sources = emptyList(),
                    rawSummary = diagResult.text.orEmpty(),
                    errorMessage = "Search executed, but no verifiable external sources were returned.",
                    isLiveSearch = true,
                    verificationReport = report
                )
            }
        }

        // 3. Honest unavailable state: neither API key nor external search provider is configured
        return ResearchResult.unavailable(
            query = query,
            reason = "Live web research tools are currently unconfigured. Responses will use internal model reasoning with an honest offline disclaimer."
        )
    }

    companion object {
        fun deduplicateSources(sources: List<ResearchSource>): List<ResearchSource> {
            val filtered = SourceEvaluationEngine.validateAndFilterSources(
                rawSources = sources,
                rejectPlaceholders = false
            )
            return filtered.validSources
        }

        fun formatEvidenceCitations(sources: List<ResearchSource>): String {
            if (sources.isEmpty()) return ""
            val b = StringBuilder()
            b.append("\n\n**Verified Sources & Evidence:**\n")
            deduplicateSources(sources).take(5).forEachIndexed { index, s ->
                val domainTag = if (s.domain.isNotBlank()) " [${s.domain}]" else ""
                val dateTag = if (!s.publicationDate.isNullOrBlank()) " (${s.publicationDate})" else ""
                b.append("${index + 1}. [${s.title}](${s.url})$domainTag$dateTag\n")
            }
            return b.toString()
        }
    }
}
