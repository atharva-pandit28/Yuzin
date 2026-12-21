package com.example.domain.specialized

/**
 * Internal Phase 44 Specialized Yuzin Intelligence categories.
 * These are internal orchestration capabilities — Yuzin remains ONE unified companion.
 */
enum class SpecializedDomain(val id: String, val displayLabel: String) {
    GENERAL_EVERYDAY("general_everyday", "General Knowledge & Everyday"),
    RESEARCH_EVIDENCE("research_evidence", "Research & Evidence-Based"),
    PROGRAMMING_ENGINEERING("programming_engineering", "Programming & Engineering"),
    MATH_LOGIC("math_logic", "Mathematics & Logical Reasoning"),
    SCIENCE_TECHNICAL("science_technical", "Science & Technical"),
    WRITING_COMMUNICATION("writing_communication", "Writing & Communication"),
    EDUCATION_TUTORING("education_tutoring", "Education & Tutoring"),
    PLANNING_PRODUCTIVITY("planning_productivity", "Planning & Productivity"),
    BUSINESS_DECISION("business_decision", "Business & Decision Support"),
    CREATIVE_BRAINSTORMING("creative_brainstorming", "Creative & Brainstorming"),
    PERSONAL_ASSISTANCE("personal_assistance", "Personal Assistance"),
    DOCUMENT_QA("document_qa", "Document Analysis & Grounded Q&A")
}

/**
 * Truthful 7-state runtime contract required by Phase 44.
 * A capability must NEVER be marked AVAILABLE solely because a class or interface exists.
 */
enum class CapabilityRuntimeState(val label: String) {
    NOT_IMPLEMENTED("Not Implemented"),
    NOT_CONFIGURED("Not Configured"),
    CONFIGURED("Configured"),
    AVAILABLE("Available"),
    DEGRADED("Degraded"),
    TEMPORARILY_UNAVAILABLE("Temporarily Unavailable"),
    FAILED("Failed")
}

enum class ReasoningDepthLevel(
    val displayLabel: String,
    val maxComposedDomains: Int,
    val maxContextSnippets: Int,
    val budgetMillis: Long
) {
    CONVERSATIONAL("Conversational", 1, 2, 1_500L),
    INFORMATIONAL("Informational", 2, 4, 3_000L),
    ANALYTICAL("Analytical", 3, 6, 5_000L),
    DEEP_TECHNICAL("Deep Technical", 3, 6, 6_000L),
    RESEARCH_HEAVY("Research-Heavy", 4, 8, 8_000L),
    HIGH_IMPACT_DECISION("High-Impact Decision", 4, 8, 8_000L)
}

enum class EvidenceLayerLabel(val displayLabel: String) {
    PERSONAL_MEMORY("Personal Memory (Consent-Gated)"),
    USER_PROVIDED_DOCUMENT("User-Provided Document"),
    APPROVED_KNOWLEDGE("Approved Knowledge Library"),
    PUBLIC_RESEARCH_SOURCE("Public Research Source"),
    MODEL_INTERPRETATION("Model-Generated Interpretation"),
    UNVERIFIED_INFORMATION("Unverified / Pending Information")
}

data class CapabilityRegistryEntry(
    val capabilityId: String,
    val displayName: String,
    val supportedDomains: List<SpecializedDomain>,
    val dependencies: List<String>,
    val runtimeState: CapabilityRuntimeState,
    val available: Boolean,
    val limitations: String,
    val fallbackBehavior: String,
    val evaluationStatus: String,
    val localTested: Boolean,
    val externallyVerified: Boolean
)

data class DomainClassificationResult(
    val primaryDomain: SpecializedDomain,
    val secondaryDomains: List<SpecializedDomain>,
    val matchedSignalsByDomain: Map<SpecializedDomain, List<String>>,
    val confidence: Float,
    val isMultiDomain: Boolean,
    val needsExternalResearch: Boolean,
    val languageHint: String
)

data class ReasoningPolicyDecision(
    val depthLevel: ReasoningDepthLevel,
    val maxComposedDomains: Int,
    val maxContextSnippets: Int,
    val budgetMillis: Long,
    val requireAssumptionCheck: Boolean,
    val requireAlternativeConsideration: Boolean,
    val requireResultVerification: Boolean,
    val rationaleSummary: String,
    val hiddenChainOfThoughtExposed: Boolean = false,
    val claimsDeepModelUsed: Boolean = false
)

data class MathVerificationResult(
    val expression: String,
    val computedValue: Double?,
    val claimedValue: Double?,
    val verifiedMatch: Boolean?,
    val detail: String
)

data class DomainExecutionArtifact(
    val domain: SpecializedDomain,
    val capabilityId: String,
    val runtimeState: CapabilityRuntimeState,
    val strategySummary: String,
    val guidanceLines: List<String>,
    val evidenceLayersUsed: List<EvidenceLayerLabel>,
    val caveats: List<String> = emptyList(),
    val mathChecks: List<MathVerificationResult> = emptyList(),
    val securityFindings: List<String> = emptyList(),
    val usedFallback: Boolean = false
)

data class QualityCheckResult(
    val dimension: String,
    val passed: Boolean,
    val detail: String,
    val isHeuristicAssessment: Boolean = true
)

data class QualityValidationReport(
    val overallPassed: Boolean,
    val checks: List<QualityCheckResult>,
    val warnings: List<String>,
    val injectionNeutralizedCount: Int = 0,
    val secretRedacted: Boolean = false,
    val isHeuristicAssessment: Boolean = true,
    val disclosure: String = "Deterministic heuristic validation only — not an independently measured accuracy score."
)

data class MultiDomainPlan(
    val requestId: String,
    val ownerIdHash: String,
    val sanitizedQuery: String,
    val classification: DomainClassificationResult,
    val reasoningPolicy: ReasoningPolicyDecision,
    val domainArtifacts: List<DomainExecutionArtifact>,
    val evidenceLayersPresent: List<EvidenceLayerLabel>,
    val unifiedPromptDirective: String,
    val userVisibleCaveats: List<String>,
    val qualityReport: QualityValidationReport,
    val sharedModelDisclaimer: String = "Handled by Yuzin's shared active model (Gemini via Firebase AI Logic); no separate specialist model was invoked.",
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val latencyMs: Long = 0L
)

data class SpecializedEvalCaseResult(
    val caseId: String,
    val split: String,
    val category: String,
    val passed: Boolean,
    val detail: String
)

data class SpecializedEvalReport(
    val split: String,
    val totalCases: Int,
    val passedCases: Int,
    val results: List<SpecializedEvalCaseResult>,
    val evaluatedAtMillis: Long = System.currentTimeMillis(),
    val honestDisclosure: String = "Local deterministic evaluation on synthetic fixtures; not an external specialist benchmark."
)

data class SpecializedDiagnosticsSnapshot(
    val ownerIdHash: String = "none",
    val roomSchemaPreservedV16: Boolean = true,
    val activeModelRouteLocked: String = "Gemini (Firebase AI Logic)",
    val totalCapabilities: Int = 0,
    val availableCapabilities: Int = 0,
    val notConfiguredCapabilities: Int = 0,
    val degradedOrFailedCapabilities: Int = 0,
    val capabilities: List<CapabilityRegistryEntry> = emptyList(),
    val lastPrimaryDomain: SpecializedDomain? = null,
    val lastSecondaryDomains: List<SpecializedDomain> = emptyList(),
    val lastReasoningDepth: ReasoningDepthLevel? = null,
    val lastQualityWarningsCount: Int = 0,
    val totalComposedRequests: Int = 0,
    val totalFallbackCount: Int = 0,
    val totalCancelledOrTimedOut: Int = 0,
    val injectionsNeutralizedCount: Int = 0,
    val lastFailureRedacted: String? = null,
    val devEvalPassed: Int = 0,
    val devEvalTotal: Int = 0,
    val heldOutEvalPassed: Int = 0,
    val heldOutEvalTotal: Int = 0,
    val specialistModelsConfigured: Boolean = false,
    val semanticEmbeddingsConfigured: Boolean = false,
    val privateConversationTrainingEnabled: Boolean = false
)
