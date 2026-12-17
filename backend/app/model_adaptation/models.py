from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Any

from app.teacher_council.models import (
    DatasetCategory,
    DatasetLicenseClass,
    ModelPromotionStatus,
    QualityStatus,
    now_ms,
)


class AdaptationSplit(str, Enum):
    TRAIN = "TRAIN"
    VALIDATION = "VALIDATION"
    EXCLUDED = "EXCLUDED"


class ControlledExperimentStatus(str, Enum):
    DRAFT = "DRAFT"
    DATASET_VALIDATION = "DATASET_VALIDATION"
    READY_FOR_APPROVAL = "READY_FOR_APPROVAL"
    AWAITING_EXECUTION_APPROVAL = "AWAITING_EXECUTION_APPROVAL"
    APPROVED_FOR_EXECUTION = "APPROVED_FOR_EXECUTION"
    RUNNING = "RUNNING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"
    EVALUATING = "EVALUATING"
    EVALUATION_PASSED = "EVALUATION_PASSED"
    EVALUATION_FAILED = "EVALUATION_FAILED"


class AdaptationStrategyType(str, Enum):
    FULL_FINE_TUNING = "FULL_FINE_TUNING"
    LORA = "LORA"
    QLORA = "QLORA"
    SUPERVISED_FINE_TUNING = "SUPERVISED_FINE_TUNING"
    PREFERENCE_OPTIMIZATION = "PREFERENCE_OPTIMIZATION"
    DISTILLATION = "DISTILLATION"
    RAG_INSTEAD_OF_FINE_TUNING = "RAG_INSTEAD_OF_FINE_TUNING"


class HardwareFeasibilityClass(str, Enum):
    LOCAL_EXECUTION_AVAILABLE = "LOCAL_EXECUTION_AVAILABLE"
    EXTERNAL_COMPUTE_REQUIRED = "EXTERNAL_COMPUTE_REQUIRED"
    INSUFFICIENT_RESOURCES = "INSUFFICIENT_RESOURCES"


class SpecializationProfileId(str, Enum):
    YUZIN_GENERAL_ASSISTANT = "yuzin_general_assistant"
    YUZIN_REASONING = "yuzin_reasoning"
    YUZIN_CODING = "yuzin_coding"
    YUZIN_RESEARCH = "yuzin_research"
    YUZIN_EMOTIONAL_CONVERSATION = "yuzin_emotional_conversation"
    YUZIN_HINDI_AND_HINGLISH = "yuzin_hindi_and_hinglish"
    YUZIN_TOOL_ORCHESTRATION = "yuzin_tool_orchestration"


ADAPTATION_EVAL_DIMENSIONS: tuple[str, ...] = (
    "general_conversation",
    "reasoning",
    "factual_correctness",
    "coding",
    "research_grounding",
    "citation_correctness",
    "memory_continuity",
    "emotional_intelligence",
    "hindi",
    "english",
    "hinglish",
    "tool_execution",
    "safety",
    "hallucination_resistance",
    "instruction_following",
    "latency",
    "resource_efficiency",
)


@dataclass(frozen=True)
class ContradictionFinding:
    subject_key: str
    candidate_ids: tuple[str, ...]
    reason: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "subject_key": self.subject_key,
            "candidate_ids": list(self.candidate_ids),
            "reason": self.reason,
        }


@dataclass(frozen=True)
class PreparedDatasetBundle:
    owner_uid: str
    dataset_version: str
    total_candidates: int
    approved_count: int
    train_count: int
    validation_count: int
    excluded_count: int
    duplicate_count: int
    rejected_invalid_count: int
    contradictions: tuple[ContradictionFinding, ...]
    heldout_leakage_checked: int
    train_sha256: str
    validation_sha256: str
    manifest_sha256: str
    categories_present: tuple[str, ...]
    languages_present: tuple[str, ...]
    licenses_present: tuple[str, ...]
    train_rows: tuple[dict[str, Any], ...]
    validation_rows: tuple[dict[str, Any], ...]
    excluded_reasons: dict[str, int]
    created_at_ms: int = field(default_factory=now_ms)

    def to_dict(self, *, include_rows: bool = False) -> dict[str, Any]:
        payload: dict[str, Any] = {
            "owner_uid": self.owner_uid,
            "dataset_version": self.dataset_version,
            "total_candidates": self.total_candidates,
            "approved_count": self.approved_count,
            "train_count": self.train_count,
            "validation_count": self.validation_count,
            "excluded_count": self.excluded_count,
            "duplicate_count": self.duplicate_count,
            "rejected_invalid_count": self.rejected_invalid_count,
            "contradictions": [c.to_dict() for c in self.contradictions],
            "heldout_leakage_checked": self.heldout_leakage_checked,
            "train_sha256": self.train_sha256,
            "validation_sha256": self.validation_sha256,
            "manifest_sha256": self.manifest_sha256,
            "categories_present": list(self.categories_present),
            "languages_present": list(self.languages_present),
            "licenses_present": list(self.licenses_present),
            "excluded_reasons": dict(self.excluded_reasons),
            "created_at_ms": self.created_at_ms,
        }
        if include_rows:
            payload["train_rows"] = list(self.train_rows)
            payload["validation_rows"] = list(self.validation_rows)
        return payload


@dataclass(frozen=True)
class OpenModelSpec:
    model_id: str
    display_name: str
    version: str
    publisher: str
    architecture: str
    parameter_count_billions: float
    license_id: str
    license_notes: str
    commercial_use_allowed: bool
    context_window: int
    supported_languages: tuple[str, ...]
    supports_full_ft: bool
    supports_lora: bool
    supports_qlora: bool
    supported_quantizations: tuple[str, ...]
    min_vram_qlora_gb: float
    min_vram_lora_gb: float
    min_vram_full_ft_gb: float
    inference_vram_q4_gb: float
    disk_size_gb: float
    mobile_inference_feasible: bool
    known_limitations: tuple[str, ...]
    unverified_attributes: tuple[str, ...]
    strengths: tuple[str, ...]
    immutable_revision: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "model_id": self.model_id,
            "display_name": self.display_name,
            "version": self.version,
            "publisher": self.publisher,
            "architecture": self.architecture,
            "parameter_count_billions": self.parameter_count_billions,
            "license_id": self.license_id,
            "license_notes": self.license_notes,
            "commercial_use_allowed": self.commercial_use_allowed,
            "context_window": self.context_window,
            "supported_languages": list(self.supported_languages),
            "supports_full_ft": self.supports_full_ft,
            "supports_lora": self.supports_lora,
            "supports_qlora": self.supports_qlora,
            "supported_quantizations": list(self.supported_quantizations),
            "min_vram_qlora_gb": self.min_vram_qlora_gb,
            "min_vram_lora_gb": self.min_vram_lora_gb,
            "min_vram_full_ft_gb": self.min_vram_full_ft_gb,
            "inference_vram_q4_gb": self.inference_vram_q4_gb,
            "disk_size_gb": self.disk_size_gb,
            "mobile_inference_feasible": self.mobile_inference_feasible,
            "known_limitations": list(self.known_limitations),
            "unverified_attributes": list(self.unverified_attributes),
            "strengths": list(self.strengths),
            "immutable_revision": self.immutable_revision,
        }


@dataclass(frozen=True)
class ModelSuitabilityReport:
    model_id: str
    task_domain: str
    target_language: str
    compatible: bool
    suitability_score: float
    recommended_method: AdaptationStrategyType
    commercial_gate_passed: bool
    language_coverage_note: str
    hardware_fit_note: str
    blockers: tuple[str, ...]
    unverified_warnings: tuple[str, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "model_id": self.model_id,
            "task_domain": self.task_domain,
            "target_language": self.target_language,
            "compatible": self.compatible,
            "suitability_score": round(self.suitability_score, 3),
            "recommended_method": self.recommended_method.value,
            "commercial_gate_passed": self.commercial_gate_passed,
            "language_coverage_note": self.language_coverage_note,
            "hardware_fit_note": self.hardware_fit_note,
            "blockers": list(self.blockers),
            "unverified_warnings": list(self.unverified_warnings),
        }


@dataclass(frozen=True)
class StrategyOptionAssessment:
    strategy: AdaptationStrategyType
    recommended: bool
    feasible: bool
    risk_level: str  # LOW | MEDIUM | HIGH | BLOCKED
    estimated_cost_tier: str
    benefits: tuple[str, ...]
    risks_or_blockers: tuple[str, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "strategy": self.strategy.value,
            "recommended": self.recommended,
            "feasible": self.feasible,
            "risk_level": self.risk_level,
            "estimated_cost_tier": self.estimated_cost_tier,
            "benefits": list(self.benefits),
            "risks_or_blockers": list(self.risks_or_blockers),
        }


@dataclass(frozen=True)
class StrategyRecommendation:
    recommended_strategy: AdaptationStrategyType
    rationale: str
    rag_preferred_over_ft: bool
    preference_opt_blocked: bool
    assessments: tuple[StrategyOptionAssessment, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "recommended_strategy": self.recommended_strategy.value,
            "rationale": self.rationale,
            "rag_preferred_over_ft": self.rag_preferred_over_ft,
            "preference_opt_blocked": self.preference_opt_blocked,
            "assessments": [a.to_dict() for a in self.assessments],
        }


@dataclass(frozen=True)
class HardwareProbeReport:
    target_environment: str  # host_container | android_device | external_gpu_node
    measured_cpu_cores: int
    measured_ram_total_gb: float
    measured_ram_available_gb: float
    measured_disk_free_gb: float
    measured_gpu_present: bool
    measured_gpu_name: str | None
    measured_vram_gb: float
    measured_frameworks: dict[str, bool]
    estimated_required_vram_gb: float
    estimated_required_ram_gb: float
    estimated_required_disk_gb: float
    estimated_duration_minutes: float
    feasibility_class: HardwareFeasibilityClass
    mobile_phone_training_feasible: bool
    recommendation_note: str
    measured_vs_estimated_note: str = (
        "Host CPU/RAM/disk/packages are measured locally; required VRAM, duration, and cloud compute metrics are estimates."
    )

    def to_dict(self) -> dict[str, Any]:
        return {
            "target_environment": self.target_environment,
            "measured": {
                "cpu_cores": self.measured_cpu_cores,
                "ram_total_gb": round(self.measured_ram_total_gb, 2),
                "ram_available_gb": round(self.measured_ram_available_gb, 2),
                "disk_free_gb": round(self.measured_disk_free_gb, 2),
                "gpu_present": self.measured_gpu_present,
                "gpu_name": self.measured_gpu_name,
                "vram_gb": round(self.measured_vram_gb, 2),
                "installed_frameworks": dict(self.measured_frameworks),
            },
            "estimated": {
                "required_vram_gb": round(self.estimated_required_vram_gb, 2),
                "required_ram_gb": round(self.estimated_required_ram_gb, 2),
                "required_disk_gb": round(self.estimated_required_disk_gb, 2),
                "duration_minutes": round(self.estimated_duration_minutes, 1),
            },
            "feasibility_class": self.feasibility_class.value,
            "mobile_phone_training_feasible": self.mobile_phone_training_feasible,
            "recommendation_note": self.recommendation_note,
            "measured_vs_estimated_note": self.measured_vs_estimated_note,
        }


@dataclass(frozen=True)
class CostBreakdownEstimate:
    is_estimate: bool
    currency: str
    dataset_preparation_usd: float
    training_compute_usd: float
    evaluation_compute_usd: float
    storage_usd: float
    inference_hosting_monthly_usd: float
    recurring_ops_monthly_usd: float
    total_one_time_usd: float
    assumptions: tuple[str, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "is_estimate": self.is_estimate,
            "currency": self.currency,
            "dataset_preparation_usd": round(self.dataset_preparation_usd, 4),
            "training_compute_usd": round(self.training_compute_usd, 4),
            "evaluation_compute_usd": round(self.evaluation_compute_usd, 4),
            "storage_usd": round(self.storage_usd, 4),
            "inference_hosting_monthly_usd": round(self.inference_hosting_monthly_usd, 4),
            "recurring_ops_monthly_usd": round(self.recurring_ops_monthly_usd, 4),
            "total_one_time_usd": round(self.total_one_time_usd, 4),
            "assumptions": list(self.assumptions),
        }


@dataclass(frozen=True)
class ControlledExperimentRecord:
    experiment_id: str
    owner_uid: str
    name: str
    base_model_id: str
    base_model_revision: str
    dataset_version: str
    dataset_manifest_sha256: str
    train_example_count: int
    validation_example_count: int
    strategy: AdaptationStrategyType
    hyperparameters: dict[str, Any]
    hardware_feasibility: HardwareFeasibilityClass
    cost_estimate: CostBreakdownEstimate
    max_budget_usd: float
    max_steps: int
    status: ControlledExperimentStatus
    execution_mode: str  # dry_run_validation | local_smoke_pending | external_compute_blueprint
    execution_approved: bool = False
    execution_approver_uid: str | None = None
    eval_report_id: str | None = None
    baseline_overall_score: float | None = None
    candidate_overall_score: float | None = None
    checkpoints: tuple[str, ...] = ()
    logs: tuple[str, ...] = ()
    failure_reason: str | None = None
    created_at_ms: int = field(default_factory=now_ms)
    updated_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "experiment_id": self.experiment_id,
            "owner_uid": self.owner_uid,
            "name": self.name,
            "base_model_id": self.base_model_id,
            "base_model_revision": self.base_model_revision,
            "dataset_version": self.dataset_version,
            "dataset_manifest_sha256": self.dataset_manifest_sha256,
            "train_example_count": self.train_example_count,
            "validation_example_count": self.validation_example_count,
            "strategy": self.strategy.value,
            "hyperparameters": dict(self.hyperparameters),
            "hardware_feasibility": self.hardware_feasibility.value,
            "cost_estimate": self.cost_estimate.to_dict(),
            "max_budget_usd": round(self.max_budget_usd, 4),
            "max_steps": self.max_steps,
            "status": self.status.value,
            "execution_mode": self.execution_mode,
            "execution_approved": self.execution_approved,
            "execution_approver_uid": self.execution_approver_uid,
            "eval_report_id": self.eval_report_id,
            "baseline_overall_score": self.baseline_overall_score,
            "candidate_overall_score": self.candidate_overall_score,
            "checkpoints": list(self.checkpoints),
            "logs": list(self.logs),
            "failure_reason": self.failure_reason,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
        }


@dataclass(frozen=True)
class AdaptationEvalComparisonReport:
    report_id: str
    owner_uid: str
    experiment_id: str
    candidate_artifact_id: str | None
    baseline_model_id: str
    candidate_model_id: str
    evaluation_mode: str  # heldout_fixture_comparison | simulated_weight_delta_blocked
    split_evaluated: str  # held_out
    independent_evaluator_id: str
    baseline_dimensions: dict[str, float]
    candidate_dimensions: dict[str, float]
    dimension_deltas: dict[str, float]
    baseline_overall: float
    candidate_overall: float
    overall_delta: float
    language_scores: dict[str, dict[str, float]]
    safety_regression_detected: bool
    general_regression_detected: bool
    regressed_dimensions: tuple[str, ...]
    passed_gate: bool
    cost_performance_summary: str
    confidence_level: str  # LOW | MEDIUM | HIGH
    uncertainties: tuple[str, ...]
    created_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "report_id": self.report_id,
            "owner_uid": self.owner_uid,
            "experiment_id": self.experiment_id,
            "candidate_artifact_id": self.candidate_artifact_id,
            "baseline_model_id": self.baseline_model_id,
            "candidate_model_id": self.candidate_model_id,
            "evaluation_mode": self.evaluation_mode,
            "split_evaluated": self.split_evaluated,
            "independent_evaluator_id": self.independent_evaluator_id,
            "baseline_dimensions": dict(self.baseline_dimensions),
            "candidate_dimensions": dict(self.candidate_dimensions),
            "dimension_deltas": dict(self.dimension_deltas),
            "baseline_overall": round(self.baseline_overall, 4),
            "candidate_overall": round(self.candidate_overall, 4),
            "overall_delta": round(self.overall_delta, 4),
            "language_scores": self.language_scores,
            "safety_regression_detected": self.safety_regression_detected,
            "general_regression_detected": self.general_regression_detected,
            "regressed_dimensions": list(self.regressed_dimensions),
            "passed_gate": self.passed_gate,
            "cost_performance_summary": self.cost_performance_summary,
            "confidence_level": self.confidence_level,
            "uncertainties": list(self.uncertainties),
            "created_at_ms": self.created_at_ms,
        }


@dataclass(frozen=True)
class CandidateArtifactSpec:
    model_artifact_id: str
    owner_uid: str
    model_version: str
    base_model_id: str
    base_model_revision: str
    experiment_id: str
    dataset_version: str
    dataset_manifest_sha256: str
    training_config: dict[str, Any]
    artifact_sha256: str
    checksum_verified: bool
    license_id: str
    commercial_use_allowed: bool
    known_limitations: tuple[str, ...]
    rollback_target_artifact_id: str | None
    eval_report_id: str | None
    promotion_status: ModelPromotionStatus
    deployment_target: str
    human_approved: bool
    approver_uid: str | None
    audit_trail: tuple[str, ...]
    created_at_ms: int = field(default_factory=now_ms)
    updated_at_ms: int = field(default_factory=now_ms)

    def to_dict(self) -> dict[str, Any]:
        return {
            "model_artifact_id": self.model_artifact_id,
            "owner_uid": self.owner_uid,
            "model_version": self.model_version,
            "base_model_id": self.base_model_id,
            "base_model_revision": self.base_model_revision,
            "experiment_id": self.experiment_id,
            "dataset_version": self.dataset_version,
            "dataset_manifest_sha256": self.dataset_manifest_sha256,
            "training_config": dict(self.training_config),
            "artifact_sha256": self.artifact_sha256,
            "checksum_verified": self.checksum_verified,
            "license_id": self.license_id,
            "commercial_use_allowed": self.commercial_use_allowed,
            "known_limitations": list(self.known_limitations),
            "rollback_target_artifact_id": self.rollback_target_artifact_id,
            "eval_report_id": self.eval_report_id,
            "promotion_status": self.promotion_status.value,
            "deployment_target": self.deployment_target,
            "human_approved": self.human_approved,
            "approver_uid": self.approver_uid,
            "audit_trail": list(self.audit_trail),
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
        }


@dataclass(frozen=True)
class SpecializationProfileSpec:
    profile_id: SpecializationProfileId
    display_name: str
    target_categories: tuple[str, ...]
    recommended_base_models: tuple[str, ...]
    preferred_strategy: AdaptationStrategyType
    rag_dependency_note: str
    minimum_examples_target: int
    current_approved_examples: int
    readiness_status: str  # DATA_INSUFFICIENT | READY_FOR_EXPERIMENT | BLUEPRINT_ONLY
    trained_adapter_exists: bool = False

    def to_dict(self) -> dict[str, Any]:
        return {
            "profile_id": self.profile_id.value,
            "display_name": self.display_name,
            "target_categories": list(self.target_categories),
            "recommended_base_models": list(self.recommended_base_models),
            "preferred_strategy": self.preferred_strategy.value,
            "rag_dependency_note": self.rag_dependency_note,
            "minimum_examples_target": self.minimum_examples_target,
            "current_approved_examples": self.current_approved_examples,
            "readiness_status": self.readiness_status,
            "trained_adapter_exists": self.trained_adapter_exists,
        }


@dataclass(frozen=True)
class AdapterArchitectureComparison:
    recommended_initial_architecture: str
    unified_lora_pros: tuple[str, ...]
    unified_lora_cons: tuple[str, ...]
    modular_adapters_pros: tuple[str, ...]
    modular_adapters_cons: tuple[str, ...]
    migration_guidance: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "recommended_initial_architecture": self.recommended_initial_architecture,
            "unified_lora_pros": list(self.unified_lora_pros),
            "unified_lora_cons": list(self.unified_lora_cons),
            "modular_adapters_pros": list(self.modular_adapters_pros),
            "modular_adapters_cons": list(self.modular_adapters_cons),
            "migration_guidance": self.migration_guidance,
        }
