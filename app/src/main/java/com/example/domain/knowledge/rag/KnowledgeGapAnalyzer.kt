package com.example.domain.knowledge.rag

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryRetrievalMatch
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.knowledge.studio.SourceReliabilityTier
import com.example.domain.research.ResearchPlan

/**
 * Phase 26 Knowledge Gap Detection & Research Escalation Analyzer.
 * Clearly distinguishes missing library knowledge vs ambiguous user queries vs time-sensitive
 * live needs, identifies impacted [KnowledgeDomain]s, recommends trustworthy source types,
 * and constructs structured [ResearchPlan] handoffs without auto-downloading external URLs.
 */
object KnowledgeGapAnalyzer {

    fun analyze(
        originalQuery: String,
        understanding: QueryUnderstandingResult,
        matches: List<LibraryRetrievalMatch>,
        reasoningReport: KnowledgeReasoningReport,
        existingResearchPlan: ResearchPlan? = null
    ): KnowledgeGapReport {
        if (!understanding.shouldRetrieveFromLibrary && understanding.isAmbiguousNeedsClarification) {
            return KnowledgeGapReport(
                gapType = KnowledgeGapType.AMBIGUOUS_USER_QUERY,
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = understanding.clarificationPromptHint
                    ?: "User query lacks a clear subject or prior conversational referent.",
                shouldSuggestIngestOrResearch = false
            )
        }

        if (!understanding.shouldRetrieveFromLibrary) {
            return KnowledgeGapReport(
                gapType = KnowledgeGapType.NO_GAP_COVERED,
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = "Skipped retrieval (${understanding.skipReason ?: "Non-factual turn"}).",
                shouldSuggestIngestOrResearch = false
            )
        }

        val detectedDomain = UniversalKnowledgeEngine.detectDomain(understanding.expandedQuery)
        val recommendedSources = recommendSourceTypesForDomain(detectedDomain, understanding.isTimeSensitiveQuery)

        if (understanding.isTimeSensitiveQuery && matches.isEmpty()) {
            val handoff = existingResearchPlan?.takeIf { it.shouldTriggerSearch }
                ?: LiveConnectorRegistry.prepareResearchHandoffPlan(understanding.expandedQuery, listOf(detectedDomain))
            return KnowledgeGapReport(
                gapType = KnowledgeGapType.TIME_SENSITIVE_LIVE_NEEDED,
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = "Query requires current/real-time updates not covered by static approved library documents.",
                missingSubTopics = listOf("Live/current data for: $originalQuery"),
                affectedDomains = listOf(detectedDomain),
                recommendedSourceTypes = recommendedSources,
                researchHandoffPlan = handoff,
                shouldSuggestIngestOrResearch = true
            )
        }

        if (matches.isEmpty() || reasoningReport.sufficiency == EvidenceSufficiency.INSUFFICIENT_OR_EMPTY) {
            val handoff = existingResearchPlan
                ?: LiveConnectorRegistry.prepareResearchHandoffPlan(understanding.expandedQuery, listOf(detectedDomain))
            return KnowledgeGapReport(
                gapType = KnowledgeGapType.MISSING_LIBRARY_TOPIC,
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = "Approved Knowledge Library has no matching evidence for '${understanding.expandedQuery}' (${detectedDomain.title}).",
                missingSubTopics = understanding.subQueries.ifEmpty { listOf(originalQuery) },
                affectedDomains = listOf(detectedDomain),
                recommendedSourceTypes = recommendedSources,
                researchHandoffPlan = handoff,
                shouldSuggestIngestOrResearch = true
            )
        }

        if (reasoningReport.contradictions.isNotEmpty()) {
            val handoff = existingResearchPlan
                ?: LiveConnectorRegistry.prepareResearchHandoffPlan(understanding.expandedQuery, listOf(detectedDomain))
            return KnowledgeGapReport(
                gapType = KnowledgeGapType.CONFLICTING_EVIDENCE,
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = "Approved documents disagree (${reasoningReport.contradictions.size} conflict(s)); higher-authority verification recommended.",
                missingSubTopics = reasoningReport.contradictions.map { "${it.contradictionType}: ${it.topicHint}" },
                affectedDomains = matches.map { it.chunk.mappedDomain }.distinct(),
                recommendedSourceTypes = listOf(SourceReliabilityTier.PRIMARY_OFFICIAL, SourceReliabilityTier.PEER_REVIEWED),
                researchHandoffPlan = handoff,
                shouldSuggestIngestOrResearch = true
            )
        }

        if (reasoningReport.unsupportedOrMissingAspects.isNotEmpty() || reasoningReport.outdatedWarnings.isNotEmpty()) {
            val handoff = existingResearchPlan
                ?: LiveConnectorRegistry.prepareResearchHandoffPlan(understanding.expandedQuery, listOf(detectedDomain))
            return KnowledgeGapReport(
                gapType = if (understanding.isTimeSensitiveQuery) {
                    KnowledgeGapType.TIME_SENSITIVE_LIVE_NEEDED
                } else {
                    KnowledgeGapType.PARTIAL_COVERAGE
                },
                originalQuery = originalQuery,
                expandedQuery = understanding.expandedQuery,
                summary = "Partial library coverage: ${(reasoningReport.unsupportedOrMissingAspects + reasoningReport.outdatedWarnings).joinToString("; ")}",
                missingSubTopics = reasoningReport.unsupportedOrMissingAspects,
                affectedDomains = (matches.map { it.chunk.mappedDomain } + detectedDomain).distinct(),
                recommendedSourceTypes = recommendedSources,
                researchHandoffPlan = handoff,
                shouldSuggestIngestOrResearch = true
            )
        }

        return KnowledgeGapReport(
            gapType = KnowledgeGapType.NO_GAP_COVERED,
            originalQuery = originalQuery,
            expandedQuery = understanding.expandedQuery,
            summary = "Covered cleanly by ${reasoningReport.uniqueDocumentCount} approved library document(s).",
            affectedDomains = matches.map { it.chunk.mappedDomain }.distinct(),
            recommendedSourceTypes = emptyList(),
            researchHandoffPlan = null,
            shouldSuggestIngestOrResearch = false
        )
    }

    private fun recommendSourceTypesForDomain(
        domain: KnowledgeDomain,
        isTimeSensitive: Boolean
    ): List<SourceReliabilityTier> {
        return when (domain) {
            KnowledgeDomain.MEDICINE_HEALTH_EDUCATION,
            KnowledgeDomain.SCIENCE_PHYSICS,
            KnowledgeDomain.CHEMISTRY_BIOLOGY,
            KnowledgeDomain.MATHEMATICS_STATISTICS ->
                listOf(SourceReliabilityTier.PEER_REVIEWED, SourceReliabilityTier.PRIMARY_OFFICIAL, SourceReliabilityTier.CURATED_REFERENCE)
            KnowledgeDomain.POLITICS_GOVERNANCE,
            KnowledgeDomain.ECONOMICS_FINANCE,
            KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS ->
                if (isTimeSensitive) {
                    listOf(SourceReliabilityTier.PRIMARY_OFFICIAL, SourceReliabilityTier.INSTITUTIONAL)
                } else {
                    listOf(SourceReliabilityTier.PRIMARY_OFFICIAL, SourceReliabilityTier.PEER_REVIEWED)
                }
            KnowledgeDomain.CS_PROGRAMMING,
            KnowledgeDomain.AI_MACHINE_LEARNING,
            KnowledgeDomain.ENGINEERING_TECHNOLOGY ->
                listOf(SourceReliabilityTier.CURATED_REFERENCE, SourceReliabilityTier.PEER_REVIEWED)
            else -> listOf(SourceReliabilityTier.CURATED_REFERENCE, SourceReliabilityTier.INSTITUTIONAL)
        }
    }
}
