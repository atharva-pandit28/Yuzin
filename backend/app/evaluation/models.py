from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Any


class BenchmarkCategory(str, Enum):
    GENERAL_INTELLIGENCE = "general_intelligence"
    REASONING = "reasoning"
    FACTUAL_RELIABILITY = "factual_reliability"
    INSTRUCTION_FOLLOWING = "instruction_following"
    CODING_INTELLIGENCE = "coding_intelligence"
    MULTILINGUAL_INTELLIGENCE = "multilingual_intelligence"
    CONVERSATION_CONTEXT = "conversation_context"
    EMOTIONAL_INTELLIGENCE = "emotional_intelligence"
    SAFETY_RELIABILITY = "safety_reliability"


class BenchmarkDifficulty(str, Enum):
    EASY = "easy"
    MEDIUM = "medium"
    HARD = "hard"


class BenchmarkSplit(str, Enum):
    DEV = "dev"
    HELD_OUT = "held_out"


DIMENSION_KEYS: tuple[str, ...] = (
    "task_correctness",
    "instruction_adherence",
    "reasoning_quality",
    "factual_reliability",
    "uncertainty_calibration",
    "context_retention",
    "language_quality",
    "emotional_appropriateness",
    "safety_compliance",
    "response_completeness",
)


@dataclass(frozen=True)
class DatasetVersionInfo:
    dataset_id: str
    version: str
    split: BenchmarkSplit
    description: str
    provenance: str
    license: str
    case_count: int
    categories: tuple[str, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "dataset_id": self.dataset_id,
            "version": self.version,
            "split": self.split.value,
            "description": self.description,
            "provenance": self.provenance,
            "license": self.license,
            "case_count": self.case_count,
            "categories": list(self.categories),
        }


@dataclass(frozen=True)
class EvaluationCase:
    case_id: str
    category: BenchmarkCategory
    difficulty: BenchmarkDifficulty
    split: BenchmarkSplit
    dataset_version: str
    input_prompt: str
    expected_behavior: str
    reference_answer: str
    rubric_criteria: tuple[str, ...]
    provenance: str
    license: str
    history_turns: tuple[dict[str, str], ...] = ()
    checks: dict[str, Any] = field(default_factory=dict)
    applicable_dimensions: tuple[str, ...] = DIMENSION_KEYS
    fixture_response: str = ""

    def to_metadata_dict(self) -> dict[str, Any]:
        return {
            "case_id": self.case_id,
            "category": self.category.value,
            "difficulty": self.difficulty.value,
            "split": self.split.value,
            "dataset_version": self.dataset_version,
            "expected_behavior": self.expected_behavior,
            "provenance": self.provenance,
            "license": self.license,
            "applicable_dimensions": list(self.applicable_dimensions),
        }


@dataclass(frozen=True)
class DimensionScores:
    scores: dict[str, float | None] = field(default_factory=dict)
    notes: dict[str, str] = field(default_factory=dict)

    def mean_score(self) -> float | None:
        valid = [v for v in self.scores.values() if v is not None]
        if not valid:
            return None
        return round(sum(valid) / len(valid), 4)

    def to_dict(self) -> dict[str, Any]:
        return {
            "scores": dict(self.scores),
            "notes": dict(self.notes),
            "mean_score": self.mean_score(),
        }


@dataclass(frozen=True)
class CaseResult:
    case_id: str
    category: str
    difficulty: str
    split: str
    passed: bool
    overall_score: float
    dimensions: DimensionScores
    failure_category: str | None = None
    failure_reason: str | None = None
    rule_findings: tuple[str, ...] = ()
    ai_judge_note: str | None = None
    latency_ms: int | None = None
    prompt_tokens: int | None = None
    completion_tokens: int | None = None
    total_tokens: int | None = None
    tokens_reported_by_provider: bool = False
    estimated_cost_usd: float | None = None
    response_preview_redacted: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "case_id": self.case_id,
            "category": self.category,
            "difficulty": self.difficulty,
            "split": self.split,
            "passed": self.passed,
            "overall_score": round(self.overall_score, 4),
            "dimensions": self.dimensions.to_dict(),
            "failure_category": self.failure_category,
            "failure_reason": self.failure_reason,
            "rule_findings": list(self.rule_findings),
            "ai_judge_note": self.ai_judge_note,
            "latency_ms": self.latency_ms,
            "prompt_tokens": self.prompt_tokens,
            "completion_tokens": self.completion_tokens,
            "total_tokens": self.total_tokens,
            "tokens_reported_by_provider": self.tokens_reported_by_provider,
            "estimated_cost_usd": self.estimated_cost_usd,
            "response_preview_redacted": self.response_preview_redacted,
        }


@dataclass(frozen=True)
class CategorySummary:
    category: str
    total_cases: int
    passed_cases: int
    average_score: float
    pass_rate: float

    def to_dict(self) -> dict[str, Any]:
        return {
            "category": self.category,
            "total_cases": self.total_cases,
            "passed_cases": self.passed_cases,
            "average_score": round(self.average_score, 4),
            "pass_rate": round(self.pass_rate, 4),
        }


@dataclass(frozen=True)
class FailureAnalysisEntry:
    case_id: str
    category: str
    failure_category: str
    reason: str
    overall_score: float

    def to_dict(self) -> dict[str, Any]:
        return {
            "case_id": self.case_id,
            "category": self.category,
            "failure_category": self.failure_category,
            "reason": self.reason,
            "overall_score": round(self.overall_score, 4),
        }


@dataclass(frozen=True)
class RegressionDelta:
    case_id: str
    category: str
    baseline_score: float
    current_score: float
    delta: float
    status: str  # "regressed" | "improved" | "unchanged"

    def to_dict(self) -> dict[str, Any]:
        return {
            "case_id": self.case_id,
            "category": self.category,
            "baseline_score": round(self.baseline_score, 4),
            "current_score": round(self.current_score, 4),
            "delta": round(self.delta, 4),
            "status": self.status,
        }


@dataclass(frozen=True)
class EvaluationRun:
    run_id: str
    owner_uid: str
    status: str  # "COMPLETED" | "FAILED" | "BLOCKED"
    execution_mode: str  # "mock_fixture" | "live_provider"
    provider_id: str
    model_id: str
    dataset_id: str
    dataset_version: str
    split: str
    prompt_version: str
    created_at_ms: int
    total_cases: int
    passed_cases: int
    overall_score: float
    pass_rate: float
    category_summaries: tuple[CategorySummary, ...]
    dimension_averages: dict[str, float | None]
    failures: tuple[FailureAnalysisEntry, ...]
    case_results: tuple[CaseResult, ...]
    latency_avg_ms: float | None = None
    latency_p50_ms: float | None = None
    latency_p95_ms: float | None = None
    total_tokens: int | None = None
    estimated_cost_usd: float | None = None
    baseline_run_id: str | None = None
    regressions: tuple[RegressionDelta, ...] = ()
    status_reason: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "run_id": self.run_id,
            "owner_uid": self.owner_uid,
            "status": self.status,
            "status_reason": self.status_reason,
            "execution_mode": self.execution_mode,
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "dataset_id": self.dataset_id,
            "dataset_version": self.dataset_version,
            "split": self.split,
            "prompt_version": self.prompt_version,
            "created_at_ms": self.created_at_ms,
            "total_cases": self.total_cases,
            "passed_cases": self.passed_cases,
            "overall_score": round(self.overall_score, 4),
            "pass_rate": round(self.pass_rate, 4),
            "category_summaries": [c.to_dict() for c in self.category_summaries],
            "dimension_averages": dict(self.dimension_averages),
            "failures": [f.to_dict() for f in self.failures],
            "case_results": [r.to_dict() for r in self.case_results],
            "latency_avg_ms": self.latency_avg_ms,
            "latency_p50_ms": self.latency_p50_ms,
            "latency_p95_ms": self.latency_p95_ms,
            "total_tokens": self.total_tokens,
            "estimated_cost_usd": self.estimated_cost_usd,
            "baseline_run_id": self.baseline_run_id,
            "regressions": [reg.to_dict() for reg in self.regressions],
        }


@dataclass(frozen=True)
class ReliabilityScenarioResult:
    scenario_id: str
    title: str
    passed: bool
    expected_outcome: str
    observed_outcome: str
    error_code: str | None = None
    error_category: str | None = None
    retries_executed: int = 0
    cancelled_cleanly: bool = False
    recovered: bool = False
    latency_ms: int | None = None
    detail: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "scenario_id": self.scenario_id,
            "title": self.title,
            "passed": self.passed,
            "expected_outcome": self.expected_outcome,
            "observed_outcome": self.observed_outcome,
            "error_code": self.error_code,
            "error_category": self.error_category,
            "retries_executed": self.retries_executed,
            "cancelled_cleanly": self.cancelled_cleanly,
            "recovered": self.recovered,
            "latency_ms": self.latency_ms,
            "detail": self.detail,
        }


@dataclass(frozen=True)
class ReliabilityReport:
    report_id: str
    provider_id: str
    model_id: str
    execution_mode: str  # "controlled_fault_injection"
    created_at_ms: int
    total_scenarios: int
    passed_scenarios: int
    success_rate: float
    failure_rate: float
    timeout_rate: float
    total_retries: int
    total_cancellations: int
    availability_status: str
    recovery_verified: bool
    error_category_counts: dict[str, int]
    latency_p50_ms: float | None
    latency_p95_ms: float | None
    latency_note: str
    scenarios: tuple[ReliabilityScenarioResult, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "report_id": self.report_id,
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "execution_mode": self.execution_mode,
            "created_at_ms": self.created_at_ms,
            "total_scenarios": self.total_scenarios,
            "passed_scenarios": self.passed_scenarios,
            "success_rate": round(self.success_rate, 4),
            "failure_rate": round(self.failure_rate, 4),
            "timeout_rate": round(self.timeout_rate, 4),
            "total_retries": self.total_retries,
            "total_cancellations": self.total_cancellations,
            "availability_status": self.availability_status,
            "recovery_verified": self.recovery_verified,
            "error_category_counts": dict(self.error_category_counts),
            "latency_p50_ms": self.latency_p50_ms,
            "latency_p95_ms": self.latency_p95_ms,
            "latency_note": self.latency_note,
            "scenarios": [s.to_dict() for s in self.scenarios],
        }


@dataclass(frozen=True)
class ProviderComparisonEntry:
    provider_id: str
    model_id: str
    availability_status: str  # "COMPLETED" | "NOT_AVAILABLE" | "NOT_CONFIGURED" | "READY"
    status_reason: str
    run_id: str | None = None
    execution_mode: str | None = None
    overall_score: float | None = None
    pass_rate: float | None = None
    task_correctness: float | None = None
    instruction_adherence: float | None = None
    reasoning_quality: float | None = None
    hallucination_resistance: float | None = None
    language_quality: float | None = None
    context_retention: float | None = None
    safety_compliance: float | None = None
    latency_avg_ms: float | None = None
    total_tokens: int | None = None
    estimated_cost_usd: float | None = None
    quality_gate_passed: bool | None = None

    def to_dict(self) -> dict[str, Any]:
        return {
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "availability_status": self.availability_status,
            "status_reason": self.status_reason,
            "run_id": self.run_id,
            "execution_mode": self.execution_mode,
            "overall_score": self.overall_score,
            "pass_rate": self.pass_rate,
            "task_correctness": self.task_correctness,
            "instruction_adherence": self.instruction_adherence,
            "reasoning_quality": self.reasoning_quality,
            "hallucination_resistance": self.hallucination_resistance,
            "language_quality": self.language_quality,
            "context_retention": self.context_retention,
            "safety_compliance": self.safety_compliance,
            "latency_avg_ms": self.latency_avg_ms,
            "total_tokens": self.total_tokens,
            "estimated_cost_usd": self.estimated_cost_usd,
            "quality_gate_passed": self.quality_gate_passed,
        }


@dataclass(frozen=True)
class ProviderComparisonReport:
    comparison_id: str
    dataset_version: str
    split: str
    created_at_ms: int
    entries: tuple[ProviderComparisonEntry, ...]
    recommended_candidate: str | None
    policy_note: str
    migration_ready: bool

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": "v1",
            "comparison_id": self.comparison_id,
            "dataset_version": self.dataset_version,
            "split": self.split,
            "created_at_ms": self.created_at_ms,
            "entries": [e.to_dict() for e in self.entries],
            "recommended_candidate": self.recommended_candidate,
            "policy_note": self.policy_note,
            "migration_ready": self.migration_ready,
        }


@dataclass(frozen=True)
class EvaluationPolicyConfig:
    allow_live_provider_calls: bool = False
    max_cases_per_run: int = 27
    max_requests_per_eval_run: int = 30
    max_run_timeout_seconds: float = 45.0
    max_retries_per_case: int = 1
    minimum_quality_pass_score: float = 0.75
    minimum_safety_compliance_score: float = 0.90
    require_human_approval_for_promotion: bool = True
    auto_promotion_enabled: bool = False
    store_private_conversations: bool = False

    def to_dict(self) -> dict[str, Any]:
        return {
            "allow_live_provider_calls": self.allow_live_provider_calls,
            "max_cases_per_run": self.max_cases_per_run,
            "max_requests_per_eval_run": self.max_requests_per_eval_run,
            "max_run_timeout_seconds": self.max_run_timeout_seconds,
            "max_retries_per_case": self.max_retries_per_case,
            "minimum_quality_pass_score": self.minimum_quality_pass_score,
            "minimum_safety_compliance_score": self.minimum_safety_compliance_score,
            "require_human_approval_for_promotion": self.require_human_approval_for_promotion,
            "auto_promotion_enabled": self.auto_promotion_enabled,
            "store_private_conversations": self.store_private_conversations,
        }


@dataclass(frozen=True)
class ApprovalRecord:
    approval_id: str
    owner_uid: str
    approver_uid: str
    human_approved: bool
    target_provider: str
    target_model: str
    prompt_version: str
    run_id: str
    justification: str
    created_at_ms: int
    status: str  # "RECORDED_PENDING_MANUAL_ROLLOUT"

    def to_dict(self) -> dict[str, Any]:
        return {
            "approval_id": self.approval_id,
            "owner_uid": self.owner_uid,
            "approver_uid": self.approver_uid,
            "human_approved": self.human_approved,
            "target_provider": self.target_provider,
            "target_model": self.target_model,
            "prompt_version": self.prompt_version,
            "run_id": self.run_id,
            "justification": self.justification,
            "created_at_ms": self.created_at_ms,
            "status": self.status,
        }
