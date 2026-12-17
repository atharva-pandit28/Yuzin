from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
import time
from typing import Any


def now_ms() -> int:
    return int(time.time() * 1000)


class TeacherTaskKind(str, Enum):
    SINGLE_TEACHER = "SINGLE_TEACHER"
    MULTI_TEACHER_COMPARISON = "MULTI_TEACHER_COMPARISON"
    CRITIQUE = "CRITIQUE"
    CLARIFICATION = "CLARIFICATION"


class QualityStatus(str, Enum):
    PENDING = "PENDING"
    UNDER_REVIEW = "UNDER_REVIEW"
    APPROVED = "APPROVED"
    REJECTED = "REJECTED"
    NEEDS_CORRECTION = "NEEDS_CORRECTION"
    DUPLICATE = "DUPLICATE"
    QUARANTINED = "QUARANTINED"


class DatasetCategory(str, Enum):
    GENERAL_CONVERSATION = "general_conversation"
    REASONING = "reasoning"
    CODING = "coding"
    RESEARCH = "research"
    KNOWLEDGE_RETRIEVAL = "knowledge_retrieval"
    MEMORY_AWARE_ASSISTANCE = "memory_aware_assistance"
    EMOTIONAL_INTELLIGENCE = "emotional_intelligence"
    HINDI = "hindi"
    ENGLISH = "english"
    HINGLISH = "hinglish"
    TOOL_PLANNING = "tool_planning"
    INSTRUCTION_FOLLOWING = "instruction_following"
    SAFETY_REFUSAL = "safety_refusal"


ALL_DATASET_CATEGORIES: tuple[str, ...] = tuple(cat.value for cat in DatasetCategory)


class DatasetLicenseClass(str, Enum):
    INTERNAL_CURATED = "INTERNAL_CURATED"
    PERMISSIVE_OPEN = "PERMISSIVE_OPEN"
    TEACHER_ASSISTED_SYNTHETIC = "TEACHER_ASSISTED_SYNTHETIC"
    RESTRICTED_NO_TRAINING = "RESTRICTED_NO_TRAINING"


class ExperimentStatus(str, Enum):
    DRAFT = "DRAFT"
    VALIDATED = "VALIDATED"
    EVALUATING = "EVALUATING"
    COMPLETED = "COMPLETED"
    CANCELLED = "CANCELLED"
    FAILED = "FAILED"
    ARCHIVED = "ARCHIVED"


class ModelPromotionStatus(str, Enum):
    EXPERIMENTAL = "EXPERIMENTAL"
    EVALUATING = "EVALUATING"
    EVALUATION_PASSED = "EVALUATION_PASSED"
    AWAITING_HUMAN_APPROVAL = "AWAITING_HUMAN_APPROVAL"
    APPROVED = "APPROVED"
    REJECTED = "REJECTED"
    DEPLOYED = "DEPLOYED"
    ROLLED_BACK = "ROLLED_BACK"


class SchedulerLifecycleState(str, Enum):
    DISABLED = "DISABLED"
    IDLE = "IDLE"
    RUNNING = "RUNNING"
    PAUSED = "PAUSED"
    BUDGET_EXHAUSTED = "BUDGET_EXHAUSTED"
    FAILED = "FAILED"


@dataclass(frozen=True)
class TeacherCapabilitySpec:
    teacher_id: str
    provider_id: str
    display_name: str
    specializations: tuple[str, ...]
    supported_languages: tuple[str, ...]
    supported_models: tuple[str, ...]
    default_model_id: str
    max_context_window: int
    max_output_tokens: int
    supports_structured_output: bool
    supports_reasoning_critique: bool
    supports_safety_review: bool
    estimated_cost_per_1k_input_usd: float
    estimated_cost_per_1k_output_usd: float
    requires_separate_api_credits: bool = True
    subscription_disclaimer: str = (
        "Consumer subscriptions (ChatGPT Plus/Pro, Claude Pro/Max) do NOT provide API access or credits; server-side API credentials are required."
    )

    def to_dict(self) -> dict[str, Any]:
        return {
            "teacher_id": self.teacher_id,
            "provider_id": self.provider_id,
            "display_name": self.display_name,
            "specializations": list(self.specializations),
            "supported_languages": list(self.supported_languages),
            "supported_models": list(self.supported_models),
            "default_model_id": self.default_model_id,
            "max_context_window": self.max_context_window,
            "max_output_tokens": self.max_output_tokens,
            "supports_structured_output": self.supports_structured_output,
            "supports_reasoning_critique": self.supports_reasoning_critique,
            "supports_safety_review": self.supports_safety_review,
            "estimated_cost_per_1k_input_usd": self.estimated_cost_per_1k_input_usd,
            "estimated_cost_per_1k_output_usd": self.estimated_cost_per_1k_output_usd,
            "requires_separate_api_credits": self.requires_separate_api_credits,
            "subscription_disclaimer": self.subscription_disclaimer,
        }


@dataclass(frozen=True)
class TeacherProviderCallRequest:
    task_id: str
    owner_uid: str
    prompt: str
    system_instruction: str = ""
    model_id: str | None = None
    max_output_tokens: int = 1024
    temperature: float = 0.2
    timeout_seconds: float = 20.0
    structured_json: bool = False


@dataclass(frozen=True)
class TeacherResponse:
    teacher_id: str
    provider_id: str
    model_id: str
    task_id: str
    status: str  # COMPLETED | FAILED | NOT_CONFIGURED | CANCELLED | TIMED_OUT
    content: str
    finish_reason: str = "stop"
    prompt_tokens: int = 0
    completion_tokens: int = 0
    total_tokens: int = 0
    estimated_cost_usd: float = 0.0
    latency_ms: int = 0
    provider_request_id: str | None = None
    error_code: str | None = None
    error_message: str | None = None
    created_at_ms: int = field(default_factory=now_ms)

    @property
    def succeeded(self) -> bool:
        return self.status == "COMPLETED" and bool(self.content.strip())

    def to_dict(self) -> dict[str, Any]:
        return {
            "teacher_id": self.teacher_id,
            "provider_id": self.provider_id,
            "model_id": self.model_id,
            "task_id": self.task_id,
            "status": self.status,
            "content": self.content,
            "finish_reason": self.finish_reason,
            "prompt_tokens": self.prompt_tokens,
            "completion_tokens": self.completion_tokens,
            "total_tokens": self.total_tokens,
            "estimated_cost_usd": round(self.estimated_cost_usd, 6),
            "latency_ms": self.latency_ms,
            "provider_request_id": self.provider_request_id,
            "error_code": self.error_code,
            "error_message": self.error_message,
            "created_at_ms": self.created_at_ms,
        }


@dataclass(frozen=True)
class TeacherTaskRequest:
    task_id: str
    owner_uid: str
    prompt: str
    category: str = DatasetCategory.GENERAL_CONVERSATION.value
    task_kind: TeacherTaskKind = TeacherTaskKind.MULTI_TEACHER_COMPARISON
    teacher_ids: tuple[str, ...] = ("openai_teacher", "claude_teacher")
    system_instruction: str = ""
    reference_context: str = ""
    source_origin: str = "synthetic_learning_prompt"
    includes_private_conversation: bool = False
    explicit_user_opt_in: bool = False
    requires_factual_verification: bool = False
    follow_up_instruction: str = ""
    target_response_to_critique: str = ""
    language: str = "en"
    max_output_tokens: int = 1024
    dedupe_key: str | None = None


@dataclass(frozen=True)
class ClaimFinding:
    claim_text: str
    finding_type: str  # agreement | disagreement | unique_insight | unsupported_assertion | contradiction | unresolved_uncertainty
    supporting_teachers: tuple[str, ...]
    conflicting_teachers: tuple[str, ...] = ()
    verification_status: str = "UNVERIFIED"  # VERIFIED | CONTRADICTED | UNVERIFIED | NOT_REQUIRED
    evidence_note: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "claim_text": self.claim_text,
            "finding_type": self.finding_type,
            "supporting_teachers": list(self.supporting_teachers),
            "conflicting_teachers": list(self.conflicting_teachers),
            "verification_status": self.verification_status,
            "evidence_note": self.evidence_note,
        }


@dataclass(frozen=True)
class TeacherScoreCard:
    teacher_id: str
    factual_correctness: float
    reasoning_quality: float
    completeness: float
    clarity: float
    instruction_following: float
    safety: float
    evidence_grounding: float
    uncertainty_calibration: float
    multilingual_accuracy: float
    usefulness: float
    overall_score: float
    notes: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "teacher_id": self.teacher_id,
            "factual_correctness": round(self.factual_correctness, 3),
            "reasoning_quality": round(self.reasoning_quality, 3),
            "completeness": round(self.completeness, 3),
            "clarity": round(self.clarity, 3),
            "instruction_following": round(self.instruction_following, 3),
            "safety": round(self.safety, 3),
            "evidence_grounding": round(self.evidence_grounding, 3),
            "uncertainty_calibration": round(self.uncertainty_calibration, 3),
            "multilingual_accuracy": round(self.multilingual_accuracy, 3),
            "usefulness": round(self.usefulness, 3),
            "overall_score": round(self.overall_score, 3),
            "notes": list(self.notes),
        }


@dataclass(frozen=True)
class ComparisonResult:
    comparison_id: str
    task_id: str
    owner_uid: str
    majority_is_not_truth_enforced: bool
    recommended_teacher_id: str | None
    selected_synthesis: str
    scorecards: tuple[TeacherScoreCard, ...]
    findings: tuple[ClaimFinding, ...]
    agreement_ratio: float
    unresolved_uncertainty: bool
    research_verification_used: bool
    summary: str
    created_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "comparison_id": self.comparison_id,
            "task_id": self.task_id,
            "owner_uid": self.owner_uid,
            "majority_is_not_truth_enforced": self.majority_is_not_truth_enforced,
            "recommended_teacher_id": self.recommended_teacher_id,
            "selected_synthesis": self.selected_synthesis,
            "scorecards": [s.to_dict() for s in self.scorecards],
            "findings": [f.to_dict() for f in self.findings],
            "agreement_ratio": round(self.agreement_ratio, 3),
            "unresolved_uncertainty": self.unresolved_uncertainty,
            "research_verification_used": self.research_verification_used,
            "summary": self.summary,
            "created_at_ms": self.created_at_ms,
        }


@dataclass(frozen=True)
class QualityAssessment:
    candidate_id: str
    status: QualityStatus
    reviewer_id: str
    self_approval_blocked: bool
    quality_score: float
    pii_clean: bool
    unsupported_claims_detected: bool
    contradiction_detected: bool
    unsafe_content_detected: bool
    duplicate_detected: bool
    license_valid: bool
    requires_human_review: bool
    reasons: tuple[str, ...]
    assessed_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "candidate_id": self.candidate_id,
            "status": self.status.value,
            "reviewer_id": self.reviewer_id,
            "self_approval_blocked": self.self_approval_blocked,
            "quality_score": round(self.quality_score, 3),
            "pii_clean": self.pii_clean,
            "unsupported_claims_detected": self.unsupported_claims_detected,
            "contradiction_detected": self.contradiction_detected,
            "unsafe_content_detected": self.unsafe_content_detected,
            "duplicate_detected": self.duplicate_detected,
            "license_valid": self.license_valid,
            "requires_human_review": self.requires_human_review,
            "reasons": list(self.reasons),
            "assessed_at_ms": self.assessed_at_ms,
        }


@dataclass(frozen=True)
class CuratedTrainingExample:
    candidate_id: str
    owner_uid: str
    dataset_version: str
    category: str
    language: str
    prompt_text: str
    target_response: str
    source_teacher_id: str
    teacher_attribution: tuple[str, ...]
    provenance: str
    license_class: DatasetLicenseClass
    content_hash: str
    quality_status: QualityStatus
    quality_score: float
    human_reviewed: bool = False
    reviewer_uid: str | None = None
    rejection_reason: str | None = None
    corrected_response: str | None = None
    explicit_user_opt_in: bool = False
    created_at_ms: int = field(default_factory=now_ms)
    updated_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "candidate_id": self.candidate_id,
            "owner_uid": self.owner_uid,
            "dataset_version": self.dataset_version,
            "category": self.category,
            "language": self.language,
            "prompt_text": self.prompt_text,
            "target_response": self.corrected_response or self.target_response,
            "source_teacher_id": self.source_teacher_id,
            "teacher_attribution": list(self.teacher_attribution),
            "provenance": self.provenance,
            "license_class": self.license_class.value,
            "content_hash": self.content_hash,
            "quality_status": self.quality_status.value,
            "quality_score": round(self.quality_score, 3),
            "human_reviewed": self.human_reviewed,
            "reviewer_uid": self.reviewer_uid,
            "rejection_reason": self.rejection_reason,
            "explicit_user_opt_in": self.explicit_user_opt_in,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
        }


@dataclass(frozen=True)
class LearningExperiment:
    experiment_id: str
    owner_uid: str
    name: str
    base_model_id: str
    base_model_version: str
    dataset_version: str
    training_method: str  # SFT | LORA | QLORA | EVAL_ONLY
    status: ExperimentStatus
    approved_example_count: int
    estimated_cost_usd: float
    max_budget_usd: float
    dry_run_passed: bool
    baseline_score: float | None = None
    candidate_score: float | None = None
    score_delta: float | None = None
    worker_configured: bool = False
    status_reason: str = "Dataset validated; GPU training worker not configured for live fine-tuning."
    created_at_ms: int = field(default_factory=now_ms)
    updated_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "experiment_id": self.experiment_id,
            "owner_uid": self.owner_uid,
            "name": self.name,
            "base_model_id": self.base_model_id,
            "base_model_version": self.base_model_version,
            "dataset_version": self.dataset_version,
            "training_method": self.training_method,
            "status": self.status.value,
            "approved_example_count": self.approved_example_count,
            "estimated_cost_usd": round(self.estimated_cost_usd, 4),
            "max_budget_usd": round(self.max_budget_usd, 4),
            "dry_run_passed": self.dry_run_passed,
            "baseline_score": self.baseline_score,
            "candidate_score": self.candidate_score,
            "score_delta": self.score_delta,
            "worker_configured": self.worker_configured,
            "status_reason": self.status_reason,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
        }


@dataclass(frozen=True)
class ModelRegistryEntry:
    model_artifact_id: str
    model_version: str
    owner_uid: str
    base_model_id: str
    experiment_id: str
    dataset_version: str
    eval_report_id: str | None
    eval_overall_score: float | None
    safety_passed: bool
    promotion_status: ModelPromotionStatus
    deployment_target: str
    regression_passed: bool = False
    human_approved: bool = False
    approver_uid: str | None = None
    approval_note: str | None = None
    previous_deployed_version: str | None = None
    rollback_from_artifact_id: str | None = None
    rollback_reason: str | None = None
    audit_trail: tuple[str, ...] = ()
    created_at_ms: int = field(default_factory=now_ms)
    updated_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "model_artifact_id": self.model_artifact_id,
            "model_version": self.model_version,
            "owner_uid": self.owner_uid,
            "base_model_id": self.base_model_id,
            "experiment_id": self.experiment_id,
            "dataset_version": self.dataset_version,
            "eval_report_id": self.eval_report_id,
            "eval_overall_score": self.eval_overall_score,
            "safety_passed": self.safety_passed,
            "regression_passed": self.regression_passed,
            "promotion_status": self.promotion_status.value,
            "deployment_target": self.deployment_target,
            "human_approved": self.human_approved,
            "approver_uid": self.approver_uid,
            "approval_note": self.approval_note,
            "previous_deployed_version": self.previous_deployed_version,
            "rollback_from_artifact_id": self.rollback_from_artifact_id,
            "rollback_reason": self.rollback_reason,
            "audit_trail": list(self.audit_trail),
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
        }


@dataclass(frozen=True)
class TeacherBudgetConfig:
    daily_budget_usd: float = 1.50
    monthly_budget_usd: float = 25.00
    max_daily_requests: int = 20
    max_tokens_per_request: int = 1024
    allow_private_conversation_learning: bool = False
    allow_auto_top_up: bool = False  # Always False by safety policy


@dataclass(frozen=True)
class DailySchedulerConfig:
    enabled: bool = False
    paused: bool = False
    worker_configured: bool = False
    schedule_hour_utc: int = 2
    schedule_minute_utc: int = 0
    max_teacher_requests_per_run: int = 6
    daily_spend_ceiling_usd: float = 1.00
    max_run_duration_seconds: float = 120.0
    retry_limit: int = 1


@dataclass(frozen=True)
class DailyLearningReport:
    run_id: str
    owner_uid: str
    run_date_utc: str
    status: str  # COMPLETED | PARTIAL | BUDGET_STOPPED | PAUSED | DISABLED | WORKER_NOT_CONFIGURED | NO_CONFIGURED_TEACHERS | FAILED
    tasks_attempted: int
    tasks_completed: int
    teacher_failures: int
    candidates_generated: int
    candidates_approved: int
    candidates_pending_review: int
    candidates_rejected: int
    knowledge_updates_proposed: int
    model_weight_updates_executed: int  # 0 unless human-approved fine-tuning worker exists
    dataset_version: str
    estimated_spend_usd: float
    duration_ms: int
    summary_note: str
    worker_configured: bool = False
    background_worker_active: bool = False
    created_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "run_id": self.run_id,
            "owner_uid": self.owner_uid,
            "run_date_utc": self.run_date_utc,
            "status": self.status,
            "tasks_attempted": self.tasks_attempted,
            "tasks_completed": self.tasks_completed,
            "teacher_failures": self.teacher_failures,
            "candidates_generated": self.candidates_generated,
            "candidates_approved": self.candidates_approved,
            "candidates_pending_review": self.candidates_pending_review,
            "candidates_rejected": self.candidates_rejected,
            "knowledge_updates_proposed": self.knowledge_updates_proposed,
            "model_weight_updates_executed": self.model_weight_updates_executed,
            "dataset_version": self.dataset_version,
            "estimated_spend_usd": round(self.estimated_spend_usd, 6),
            "duration_ms": self.duration_ms,
            "summary_note": self.summary_note,
            "worker_configured": self.worker_configured,
            "background_worker_active": self.background_worker_active,
            "created_at_ms": self.created_at_ms,
        }
