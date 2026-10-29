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
        if (!ResearchQueryClassifier.shouldTriggerResearch(query, mode)) {
            return ResearchResult.empty(query)
        }

        // 1. Try external provider if registered
        if (externalProvider != null && externalProvider.isAvailable) {
            val result = externalProvider.performResearch(query)
            if (result.status == ResearchStatus.VERIFIED) {
                return result.copy(sources = deduplicateSources(result.sources))
            }
        }

        // 2. If Gemini is available, Google Search Grounding is handled during generation
        if (geminiApiService.hasValidApiKey()) {
            return ResearchResult(
                query = query,
                status = ResearchStatus.VERIFIED,
                isLiveSearch = true
            )
        }

        // 3. Honest unavailable state: neither API key nor external search provider is configured
        return ResearchResult.unavailable(
            query = query,
            reason = "Live web research tools are currently unconfigured. Responses will use internal model reasoning with an honest offline disclaimer."
        )
    }

    companion object {
        fun deduplicateSources(sources: List<ResearchSource>): List<ResearchSource> {
            val seen = mutableSetOf<String>()
            val result = mutableListOf<ResearchSource>()
            for (source in sources) {
                val cleanUrl = source.url.trim().removeSuffix("/")
                if (cleanUrl.isNotBlank() && seen.add(cleanUrl.lowercase())) {
                    result.add(source)
                }
            }
            return result
        }

        fun formatEvidenceCitations(sources: List<ResearchSource>): String {
            if (sources.isEmpty()) return ""
            val b = StringBuilder()
            b.append("\n\n**Verified Sources & Evidence:**\n")
            sources.take(5).forEachIndexed { index, s ->
                val domainTag = if (s.domain.isNotBlank()) " [${s.domain}]" else ""
                b.append("${index + 1}. [${s.title}](${s.url})$domainTag\n")
            }
            return b.toString()
        }
    }
}
