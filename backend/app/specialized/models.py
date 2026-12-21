"""Pure-stdlib models for Phase 44 Specialized Yuzin Intelligence."""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Dict, List, Optional


class SpecializedDomain(str, Enum):
    GENERAL_EVERYDAY = "general_everyday"
    RESEARCH_EVIDENCE = "research_evidence"
    PROGRAMMING_ENGINEERING = "programming_engineering"
    MATH_LOGIC = "math_logic"
    SCIENCE_TECHNICAL = "science_technical"
    WRITING_COMMUNICATION = "writing_communication"
    EDUCATION_TUTORING = "education_tutoring"
    PLANNING_PRODUCTIVITY = "planning_productivity"
    BUSINESS_DECISION = "business_decision"
    CREATIVE_BRAINSTORMING = "creative_brainstorming"
    PERSONAL_ASSISTANCE = "personal_assistance"
    DOCUMENT_QA = "document_qa"


class CapabilityRuntimeState(str, Enum):
    NOT_IMPLEMENTED = "NOT_IMPLEMENTED"
    NOT_CONFIGURED = "NOT_CONFIGURED"
    CONFIGURED = "CONFIGURED"
    AVAILABLE = "AVAILABLE"
    DEGRADED = "DEGRADED"
    TEMPORARILY_UNAVAILABLE = "TEMPORARILY_UNAVAILABLE"
    FAILED = "FAILED"


class ReasoningDepthLevel(str, Enum):
    CONVERSATIONAL = "CONVERSATIONAL"
    INFORMATIONAL = "INFORMATIONAL"
    ANALYTICAL = "ANALYTICAL"
    DEEP_TECHNICAL = "DEEP_TECHNICAL"
    RESEARCH_HEAVY = "RESEARCH_HEAVY"
    HIGH_IMPACT_DECISION = "HIGH_IMPACT_DECISION"


class EvidenceLayerLabel(str, Enum):
    PERSONAL_MEMORY = "Personal Memory (Consent-Gated)"
    USER_PROVIDED_DOCUMENT = "User-Provided Document"
    APPROVED_KNOWLEDGE = "Approved Knowledge Library"
    PUBLIC_RESEARCH_SOURCE = "Public Research Source"
    MODEL_INTERPRETATION = "Model-Generated Interpretation"
    UNVERIFIED_INFORMATION = "Unverified / Pending Information"


@dataclass(frozen=True)
class CapabilityRegistryEntry:
    capability_id: str
    display_name: str
    supported_domains: List[SpecializedDomain]
    dependencies: List[str]
    runtime_state: CapabilityRuntimeState
    available: bool
    limitations: str
    fallback_behavior: str
    evaluation_status: str
    local_tested: bool
    externally_verified: bool


@dataclass
class DomainClassificationResult:
    primary_domain: SpecializedDomain
    secondary_domains: List[SpecializedDomain]
    matched_signals: Dict[str, List[str]]
    confidence: float
    is_multi_domain: bool
    needs_external_research: bool
    language_hint: str


@dataclass
class ReasoningPolicyDecision:
    depth_level: ReasoningDepthLevel
    max_composed_domains: int
    max_context_snippets: int
    budget_ms: int
    require_assumption_check: bool
    require_alternative_consideration: bool
    require_result_verification: bool
    rationale_summary: str
    hidden_chain_of_thought_exposed: bool = False
    claims_deep_model_used: bool = False


@dataclass
class MathVerificationResult:
    expression: str
    computed_value: Optional[float]
    claimed_value: Optional[float]
    verified_match: Optional[bool]
    detail: str


@dataclass
class DomainExecutionArtifact:
    domain: SpecializedDomain
    capability_id: str
    runtime_state: CapabilityRuntimeState
    strategy_summary: str
    guidance_lines: List[str]
    evidence_layers: List[EvidenceLayerLabel]
    caveats: List[str] = field(default_factory=list)
    math_checks: List[MathVerificationResult] = field(default_factory=list)
    security_findings: List[str] = field(default_factory=list)
    used_fallback: bool = False


@dataclass
class QualityCheckResult:
    dimension: str
    passed: bool
    detail: str
    is_heuristic_assessment: bool = True


@dataclass
class QualityValidationReport:
    overall_passed: bool
    checks: List[QualityCheckResult]
    warnings: List[str]
    injection_neutralized_count: int = 0
    secret_redacted: bool = False
    is_heuristic_assessment: bool = True
    disclosure: str = "Deterministic heuristic validation only — not an independently measured accuracy score."


@dataclass
class MultiDomainPlan:
    request_id: str
    owner_id_hash: str
    sanitized_query: str
    classification: DomainClassificationResult
    reasoning_policy: ReasoningPolicyDecision
    domain_artifacts: List[DomainExecutionArtifact]
    evidence_layers_present: List[EvidenceLayerLabel]
    unified_prompt_directive: str
    user_visible_caveats: List[str]
    quality_report: QualityValidationReport
    shared_model_disclaimer: str = (
        "Handled by Yuzin's shared active model; no separate specialist model was invoked."
    )
    cancelled: bool = False
    timed_out: bool = False
    latency_ms: int = 0


@dataclass
class SpecializedEvalCaseResult:
    case_id: str
    split: str
    category: str
    passed: bool
    detail: str


@dataclass
class SpecializedEvalReport:
    split: str
    total_cases: int
    passed_cases: int
    results: List[SpecializedEvalCaseResult]
    honest_disclosure: str = (
        "Local deterministic evaluation on synthetic fixtures; not an external specialist benchmark."
    )
