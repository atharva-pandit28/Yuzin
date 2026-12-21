package com.example.domain.reasoning

import com.example.domain.specialized.CapabilityRegistryEntry
import com.example.domain.specialized.CapabilityRuntimeState

enum class ReasoningWorkflowKind(val id: String, val displayLabel: String) {
    COMPLEX_QUESTION("complex_question", "Complex Question Analysis"),
    TECHNICAL_TROUBLESHOOTING("technical_troubleshooting", "Technical Troubleshooting"),
    PROGRAMMING_PROBLEM("programming_problem", "Programming Problem Solving"),
    CODE_REVIEW("code_review", "Code Review"),
    ARCHITECTURE_DESIGN("architecture_design", "Architecture Design"),
    MATH_PROBLEM("math_problem", "Mathematical Problem Solving"),
    RESEARCH_TECHNICAL("research_technical", "Research-Supported Technical Analysis"),
    MULTI_DOMAIN_PLANNING("multi_domain_planning", "Multi-Domain Technical Planning"),
    TEST_AND_FAILURE_ANALYSIS("test_failure_analysis", "Test Design & Failure Analysis"),
    SECURITY_CODE_REVIEW("security_code_review", "Security-Oriented Code Review")
}

enum class ReasoningStatus(val label: String) {
    COMPLETED("Completed"),
    INCOMPLETE("Incomplete"),
    CANCELLED("Cancelled"),
    TIMED_OUT("Timed Out"),
    FAILED("Failed")
}

enum class SecuritySeverity(val label: String, val rank: Int) {
    CRITICAL("Critical", 5),
    HIGH("High", 4),
    MEDIUM("Medium", 3),
    LOW("Low", 2),
    INFO("Info", 1)
}

enum class FindingConfidence(val label: String) {
    CONFIRMED_STATIC_PATTERN("Confirmed Static Pattern"),
    POTENTIAL_VULNERABILITY("Potential Vulnerability"),
    CONTEXT_DEPENDENT("Context-Dependent Concern"),
    POSSIBLE_FALSE_POSITIVE("Possible False Positive"),
    NOT_ANALYZED("Not Analyzed")
}

data class ReasoningStepRecord(
    val stepIndex: Int,
    val phase: String,
    val summary: String,
    val verified: Boolean = false,
    val note: String = ""
)

data class StaticSecurityFinding(
    val ruleId: String,
    val category: String,
    val severity: SecuritySeverity,
    val confidence: FindingConfidence,
    val explanation: String,
    val remediation: String,
    val lineNumber: Int? = null
)

data class CodeUnderstandingSummary(
    val language: String,
    val lineCount: Int,
    val symbols: List<String>,
    val importsOrDeps: List<String>,
    val branchCount: Int,
    val hasErrorHandling: Boolean,
    val likelyEntryNote: String,
    val codeCommentsSanitized: Boolean = false
)

data class StackTraceAnalysis(
    val detected: Boolean,
    val errorType: String,
    val symptomSummary: String,
    val likelyRootCause: String,
    val suggestedFixSteps: List<String>,
    val regressionRisks: List<String>,
    val topFrames: List<String>
)

data class TestCaseProposal(
    val title: String,
    val kind: String,
    val rationale: String,
    val executed: Boolean = false
)

data class CodeAnalysisReport(
    val understanding: CodeUnderstandingSummary,
    val stackTrace: StackTraceAnalysis,
    val securityFindings: List<StaticSecurityFinding>,
    val reviewNotes: List<String>,
    val proposedTests: List<TestCaseProposal>,
    val executionSandboxState: CapabilityRuntimeState = CapabilityRuntimeState.NOT_CONFIGURED,
    val executionAttempted: Boolean = false,
    val executionDisclaimer: String = "Code was statically inspected only — NOT compiled, executed, or passed in a sandbox.",
    val securityCertificationClaimed: Boolean = false
)

data class UnitCheckResult(
    val dimension: String,
    val consistent: Boolean,
    val detail: String
)

data class AdvancedMathResult(
    val verifiedExpressions: List<String>,
    val mismatches: List<String>,
    val boundaryWarnings: List<String>,
    val contradictions: List<String>,
    val unitChecks: List<UnitCheckResult>,
    val requiresSymbolicOrExternal: Boolean,
    val assumptionsNote: String,
    val formalProofClaimed: Boolean = false
)

data class SolutionQualityCheck(
    val dimension: String,
    val passed: Boolean,
    val detail: String
)

data class SolutionQualityReport(
    val overallPassed: Boolean,
    val checks: List<SolutionQualityCheck>,
    val warnings: List<String>,
    val isHeuristicAssessment: Boolean = true,
    val honestDisclosure: String = "Deterministic self-check only; not an independently measured accuracy percentage."
)

data class ReasoningPlanResult(
    val requestId: String,
    val ownerIdHash: String,
    val workflow: ReasoningWorkflowKind,
    val status: ReasoningStatus,
    val steps: List<ReasoningStepRecord>,
    val assumptions: List<String>,
    val constraints: List<String>,
    val alternatives: List<String>,
    val contradictions: List<String>,
    val codeReport: CodeAnalysisReport? = null,
    val mathResult: AdvancedMathResult? = null,
    val qualityReport: SolutionQualityReport,
    val conciseSummary: String,
    val uncertaintyNotes: List<String>,
    val loopPrevented: Boolean = false,
    val hiddenChainOfThoughtExposed: Boolean = false,
    val injectionPatternsNeutralized: Int = 0,
    val secretRedacted: Boolean = false,
    val latencyMs: Long = 0L
)

data class ReasoningEvalCaseResult(
    val caseId: String,
    val split: String,
    val category: String,
    val passed: Boolean,
    val detail: String
)

data class ReasoningEvalReport(
    val split: String,
    val totalCases: Int,
    val passedCases: Int,
    val results: List<ReasoningEvalCaseResult>,
    val honestDisclosure: String = "Local deterministic fixture evaluation; not an external accuracy or security certification benchmark."
)

data class ReasoningCodingDiagnosticsSnapshot(
    val ownerIdHash: String = "none",
    val roomSchemaPreservedV16: Boolean = true,
    val extendedCapabilitiesCount: Int = 0,
    val reasoningState: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE,
    val codingState: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE,
    val staticAnalysisState: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE,
    val mathVerificationState: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE,
    val executionSandboxState: CapabilityRuntimeState = CapabilityRuntimeState.NOT_CONFIGURED,
    val validationState: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE,
    val totalReasoningRuns: Int = 0,
    val totalSecurityFindings: Int = 0,
    val totalIncompleteOrAborted: Int = 0,
    val totalInjectionsNeutralized: Int = 0,
    val lastWorkflow: ReasoningWorkflowKind? = null,
    val lastStatus: ReasoningStatus? = null,
    val devEvalPassed: Int = 0,
    val devEvalTotal: Int = 0,
    val heldOutEvalPassed: Int = 0,
    val heldOutEvalTotal: Int = 0,
    val lastFailureRedacted: String? = null,
    val capabilities: List<CapabilityRegistryEntry> = emptyList()
)
