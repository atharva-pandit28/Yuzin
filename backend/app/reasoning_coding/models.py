"""Phase 45 pure-stdlib dataclasses and enums mirroring Android models."""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import List, Optional

from app.specialized.models import CapabilityRegistryEntry, CapabilityRuntimeState


class ReasoningWorkflowKind(str, Enum):
    COMPLEX_QUESTION = "complex_question"
    TECHNICAL_TROUBLESHOOTING = "technical_troubleshooting"
    PROGRAMMING_PROBLEM = "programming_problem"
    CODE_REVIEW = "code_review"
    ARCHITECTURE_DESIGN = "architecture_design"
    MATH_PROBLEM = "math_problem"
    RESEARCH_TECHNICAL = "research_technical"
    MULTI_DOMAIN_PLANNING = "multi_domain_planning"
    TEST_AND_FAILURE_ANALYSIS = "test_failure_analysis"
    SECURITY_CODE_REVIEW = "security_code_review"


class ReasoningStatus(str, Enum):
    COMPLETED = "completed"
    INCOMPLETE = "incomplete"
    CANCELLED = "cancelled"
    TIMED_OUT = "timed_out"
    FAILED = "failed"


class SecuritySeverity(str, Enum):
    CRITICAL = "critical"
    HIGH = "high"
    MEDIUM = "medium"
    LOW = "low"
    INFO = "info"

    @property
    def rank(self) -> int:
        return {
            SecuritySeverity.CRITICAL: 5,
            SecuritySeverity.HIGH: 4,
            SecuritySeverity.MEDIUM: 3,
            SecuritySeverity.LOW: 2,
            SecuritySeverity.INFO: 1,
        }[self]


class FindingConfidence(str, Enum):
    CONFIRMED_STATIC_PATTERN = "confirmed_static_pattern"
    POTENTIAL_VULNERABILITY = "potential_vulnerability"
    CONTEXT_DEPENDENT = "context_dependent"
    POSSIBLE_FALSE_POSITIVE = "possible_false_positive"
    NOT_ANALYZED = "not_analyzed"


@dataclass
class ReasoningStepRecord:
    step_index: int
    phase: str
    summary: str
    verified: bool = False
    note: str = ""


@dataclass
class StaticSecurityFinding:
    rule_id: str
    category: str
    severity: SecuritySeverity
    confidence: FindingConfidence
    explanation: str
    remediation: str
    line_number: Optional[int] = None


@dataclass
class CodeUnderstandingSummary:
    language: str
    line_count: int
    symbols: List[str]
    imports_or_deps: List[str]
    branch_count: int
    has_error_handling: bool
    likely_entry_note: str
    code_comments_sanitized: bool = False


@dataclass
class StackTraceAnalysis:
    detected: bool
    error_type: str
    symptom_summary: str
    likely_root_cause: str
    suggested_fix_steps: List[str]
    regression_risks: List[str]
    top_frames: List[str]


@dataclass
class TestCaseProposal:
    title: str
    kind: str
    rationale: str
    executed: bool = False


@dataclass
class CodeAnalysisReport:
    understanding: CodeUnderstandingSummary
    stack_trace: StackTraceAnalysis
    security_findings: List[StaticSecurityFinding]
    review_notes: List[str]
    proposed_tests: List[TestCaseProposal]
    execution_sandbox_state: CapabilityRuntimeState = CapabilityRuntimeState.NOT_CONFIGURED
    execution_attempted: bool = False
    execution_disclaimer: str = (
        "Code was statically inspected only — NOT compiled, executed, or passed in a sandbox."
    )
    security_certification_claimed: bool = False


@dataclass
class UnitCheckResult:
    dimension: str
    consistent: bool
    detail: str


@dataclass
class AdvancedMathResult:
    verified_expressions: List[str]
    mismatches: List[str]
    boundary_warnings: List[str]
    contradictions: List[str]
    unit_checks: List[UnitCheckResult]
    requires_symbolic_or_external: bool
    assumptions_note: str
    formal_proof_claimed: bool = False


@dataclass
class SolutionQualityCheck:
    dimension: str
    passed: bool
    detail: str


@dataclass
class SolutionQualityReport:
    overall_passed: bool
    checks: List[SolutionQualityCheck]
    warnings: List[str]
    is_heuristic_assessment: bool = True
    honest_disclosure: str = (
        "Deterministic self-check only; not an independently measured accuracy percentage."
    )


@dataclass
class ReasoningPlanResult:
    request_id: str
    owner_id_hash: str
    workflow: ReasoningWorkflowKind
    status: ReasoningStatus
    steps: List[ReasoningStepRecord]
    assumptions: List[str]
    constraints: List[str]
    alternatives: List[str]
    contradictions: List[str]
    code_report: Optional[CodeAnalysisReport]
    math_result: Optional[AdvancedMathResult]
    quality_report: SolutionQualityReport
    concise_summary: str
    uncertainty_notes: List[str]
    loop_prevented: bool = False
    hidden_chain_of_thought_exposed: bool = False
    injection_patterns_neutralized: int = 0
    secret_redacted: bool = False
    latency_ms: float = 0.0


@dataclass
class ReasoningEvalCaseResult:
    case_id: str
    split: str
    category: str
    passed: bool
    detail: str


@dataclass
class ReasoningEvalReport:
    split: str
    total_cases: int
    passed_cases: int
    results: List[ReasoningEvalCaseResult]
    honest_disclosure: str = (
        "Local deterministic fixture evaluation; not an external accuracy or security certification benchmark."
    )


@dataclass
class ReasoningCodingDiagnosticsSnapshot:
    owner_id_hash: str = "none"
    extended_capabilities_count: int = 0
    reasoning_state: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE
    coding_state: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE
    static_analysis_state: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE
    math_verification_state: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE
    execution_sandbox_state: CapabilityRuntimeState = CapabilityRuntimeState.NOT_CONFIGURED
    validation_state: CapabilityRuntimeState = CapabilityRuntimeState.AVAILABLE
    total_reasoning_runs: int = 0
    total_security_findings: int = 0
    total_incomplete_or_aborted: int = 0
    total_injections_neutralized: int = 0
    last_workflow: Optional[ReasoningWorkflowKind] = None
    last_status: Optional[ReasoningStatus] = None
    dev_eval_passed: int = 0
    dev_eval_total: int = 0
    held_out_eval_passed: int = 0
    held_out_eval_total: int = 0
    last_failure_redacted: Optional[str] = None
    capabilities: List[CapabilityRegistryEntry] = field(default_factory=list)
