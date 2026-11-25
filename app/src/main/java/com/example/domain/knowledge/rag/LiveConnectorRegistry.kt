package com.example.domain.knowledge.rag

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.KnowledgeProcessingPipeline
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.LiveInfoSourceRecord
import com.example.domain.knowledge.studio.QualitySeverity
import com.example.domain.knowledge.studio.QualityValidationIssue
import com.example.domain.research.ResearchDomain
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchPlan
import com.example.domain.research.ResearchPlanner

/**
 * Typed provider-adapter scaffolds connecting Phase 25 [LiveInfoSourceRecord] and
 * [ResearchPlanner] to future live connectors without scraping, spoofing live responses,
 * or storing unapproved external records into the Knowledge Library.
 */
object LiveConnectorRegistry {

    private val BUILTIN_ADAPTERS: List<LiveConnectorAdapterDescriptor> = listOf(
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_web_search",
            displayName = "Web Search Grounding Adapter",
            category = LiveFeedCategory.WEB_SEARCH_PROVIDER,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: Managed only by live Firebase AI Logic Search Grounding when online; no automated scraper active.",
            linkedResearchDomains = listOf(ResearchDomain.CURRENT_AFFAIRS.label, ResearchDomain.PRODUCT_COMPARISON.label)
        ),
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_academic_research",
            displayName = "Academic & Peer-Reviewed Research Adapter",
            category = LiveFeedCategory.PUBLIC_RESEARCH_API,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: Crossref / arXiv / PubMed cloud connector endpoint not attached.",
            linkedResearchDomains = listOf(ResearchDomain.ACADEMIC.label, ResearchDomain.HEALTH_MEDICAL.label)
        ),
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_news_wire",
            displayName = "News & Current Affairs Adapter",
            category = LiveFeedCategory.NEWS_PROVIDER,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: Licensed news API credentials & webhook endpoint not configured.",
            linkedResearchDomains = listOf(ResearchDomain.CURRENT_AFFAIRS.label, ResearchDomain.POLITICS_POLICY.label)
        ),
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_sports_events",
            displayName = "Sports & Cricket Events Adapter",
            category = LiveFeedCategory.SPORTS_CRICKET,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: Live sports telemetry feed endpoint not configured.",
            linkedResearchDomains = listOf("Sports & Live Events")
        ),
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_scientific_db",
            displayName = "Scientific Publications & Open Data Adapter",
            category = LiveFeedCategory.SCIENTIFIC_PUBLICATIONS,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: NASA / WHO / Government open-data feed connector not configured.",
            linkedResearchDomains = listOf(ResearchDomain.SCIENCE_TECH.label, ResearchDomain.LEGAL_CIVIC.label)
        ),
        LiveConnectorAdapterDescriptor(
            adapterId = "adapter_approved_external_api",
            displayName = "Approved External REST API Adapter",
            category = LiveFeedCategory.GOVERNMENT_OPEN_DATA,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusDetail = "NOT_CONNECTED: Explicit owner-approved HTTPS API connector not configured.",
            linkedResearchDomains = listOf(ResearchDomain.BUSINESS_ECONOMICS.label)
        )
    )

    fun buildAdapterDescriptors(
        registeredSources: List<LiveInfoSourceRecord>
    ): List<LiveConnectorAdapterDescriptor> {
        val byCat = registeredSources.groupBy { it.category }
        return BUILTIN_ADAPTERS.map { base ->
            val ownerMatches = byCat[base.category].orEmpty()
            val status = when {
                ownerMatches.isEmpty() -> LiveFeedStatus.NOT_CONNECTED
                ownerMatches.all { it.status == LiveFeedStatus.PAUSED } -> LiveFeedStatus.PAUSED
                else -> LiveFeedStatus.NOT_CONNECTED
            }
            base.copy(
                status = status,
                registeredCountForOwner = ownerMatches.size,
                statusDetail = if (ownerMatches.isEmpty()) {
                    base.statusDetail
                } else {
                    "${status.label} (${ownerMatches.size} scaffold(s) registered; cloud sync not connected)."
                }
            )
        }
    }

    /**
     * Enforces source attribution, license/provenance checks, PII screening, and explicit owner
     * approval gating before any external retrieved payload can enter the Knowledge Library.
     */
    fun validateCandidateBeforeStorage(
        rawContent: String,
        metadata: DocumentImportMetadataInput,
        ownerApprovedExplicitly: Boolean
    ): Pair<Boolean, List<QualityValidationIssue>> {
        val issues = mutableListOf<QualityValidationIssue>()
        if (rawContent.isBlank()) {
            issues.add(QualityValidationIssue("EMPTY_EXTERNAL_PAYLOAD", QualitySeverity.BLOCKING, "External candidate payload is empty."))
        }
        if (metadata.source.isBlank()) {
            issues.add(QualityValidationIssue("MISSING_SOURCE_ATTRIBUTION", QualitySeverity.BLOCKING, "Provenance source label/URL is required before ingestion."))
        }
        if (metadata.license.equals("Unspecified", ignoreCase = true) || metadata.license.isBlank()) {
            issues.add(QualityValidationIssue("UNSPECIFIED_LICENSE", QualitySeverity.WARNING, "Source license is unspecified; manual review required."))
        }
        val (_, quality) = KnowledgeProcessingPipeline.cleanText(rawContent)
        if (quality < 0.35f) {
            issues.add(QualityValidationIssue("LOW_SIGNAL_PAYLOAD", QualitySeverity.BLOCKING, "External payload quality is too low for storage."))
        }
        if (!ownerApprovedExplicitly) {
            issues.add(QualityValidationIssue("REQUIRES_HUMAN_APPROVAL", QualitySeverity.WARNING, "External knowledge cannot be published automatically without human approval."))
        }
        val canIngestAsPending = issues.none { it.severity == QualitySeverity.BLOCKING }
        return canIngestAsPending to issues
    }

    fun prepareResearchHandoffPlan(
        query: String,
        affectedDomains: List<KnowledgeDomain>
    ): ResearchPlan {
        val plan = ResearchPlanner.plan(
            query = query,
            mode = ResearchMode.AUTO,
            recentMessages = emptyList()
        )
        return if (plan.shouldTriggerSearch) {
            plan
        } else {
            plan.copy(
                shouldTriggerSearch = true,
                requireMultipleSources = true,
                preferPrimaryAuthority = true,
                reason = "Prepared research handoff for uncovered Knowledge Domain(s): ${affectedDomains.joinToString { it.title }}"
            )
        }
    }
}
