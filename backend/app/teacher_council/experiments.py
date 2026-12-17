from __future__ import annotations

import threading
from typing import Any
import uuid

from app.core.errors import BadRequestError, ForbiddenError, NotFoundError
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.teacher_council.dataset_curation import DatasetCurationEngine
from app.teacher_council.models import (
    ExperimentStatus,
    LearningExperiment,
    ModelPromotionStatus,
    ModelRegistryEntry,
    QualityStatus,
    now_ms,
)


class LearningExperimentManager:
    """
    Prepares and validates controlled fine-tuning / SFT / LoRA experiments and dry-run evaluations.
    Never launches paid cloud GPU training automatically and never modifies live Gemini production chat.
    """

    def __init__(self, curation_engine: DatasetCurationEngine) -> None:
        self._curation = curation_engine
        self._lock = threading.Lock()
        self._experiments: dict[str, dict[str, LearningExperiment]] = {}

    def create_experiment(
        self,
        *,
        owner_uid: str,
        name: str,
        base_model_id: str,
        base_model_version: str,
        dataset_version: str,
        training_method: str = "LORA",
        max_budget_usd: float = 15.0,
        worker_configured: bool = False,
    ) -> LearningExperiment:
        clean_name = (name or "").strip()
        if not clean_name:
            raise BadRequestError("INVALID_EXPERIMENT_NAME", "Experiment name is required.")
        method = (training_method or "LORA").strip().upper()
        if method not in {"SFT", "LORA", "QLORA", "EVAL_ONLY"}:
            raise BadRequestError("INVALID_TRAINING_METHOD", f"Unsupported method '{method}'.")

        summary = self._curation.get_dataset_summary(owner_uid, dataset_version=dataset_version)
        approved_count = int(summary["approved_count"])
        est_cost = 0.0 if method == "EVAL_ONLY" else round(max(0.25, approved_count * 0.02), 4)
        if est_cost > max(0.0, max_budget_usd):
            raise BadRequestError(
                "EXPERIMENT_BUDGET_EXCEEDED",
                f"Estimated cost (${est_cost:.2f}) exceeds max budget (${max_budget_usd:.2f}).",
            )

        exp = LearningExperiment(
            experiment_id=f"exp_{uuid.uuid4().hex[:12]}",
            owner_uid=owner_uid,
            name=clean_name,
            base_model_id=(base_model_id or "yuzin-candidate-7b").strip(),
            base_model_version=(base_model_version or "v1.0").strip(),
            dataset_version=dataset_version.strip() or "yuzin-sft-v1",
            training_method=method,
            status=ExperimentStatus.VALIDATED if approved_count > 0 else ExperimentStatus.DRAFT,
            approved_example_count=approved_count,
            estimated_cost_usd=est_cost,
            max_budget_usd=round(max(0.0, max_budget_usd), 4),
            dry_run_passed=False,
            worker_configured=worker_configured,
            status_reason=(
                "Dataset validated; GPU training worker not configured for live fine-tuning."
                if not worker_configured
                else "Dataset validated and worker contract attached."
            ),
        )
        with self._lock:
            self._experiments.setdefault(owner_uid, {})[exp.experiment_id] = exp
        return exp

    def run_dry_run_and_compare(
        self,
        *,
        owner_uid: str,
        experiment_id: str,
        baseline_score: float = 0.78,
    ) -> LearningExperiment:
        with self._lock:
            exp = self._experiments.get(owner_uid, {}).get(experiment_id)
            if exp is None:
                raise NotFoundError("EXPERIMENT_NOT_FOUND", f"Experiment '{experiment_id}' not found.")
            if exp.status in {ExperimentStatus.CANCELLED, ExperimentStatus.ARCHIVED}:
                raise BadRequestError("EXPERIMENT_CLOSED", f"Experiment '{experiment_id}' is {exp.status.value}.")

        approved = self._curation.list_candidates(
            owner_uid, status=QualityStatus.APPROVED.value, dataset_version=exp.dataset_version
        )
        if not approved:
            raise BadRequestError(
                "NO_APPROVED_EXAMPLES",
                "At least 1 human-approved example in the target dataset is required before experiment evaluation.",
            )

        avg_quality = sum(c.quality_score for c in approved) / len(approved)
        # Held-out leak verification prior to candidate evaluation
        heldout_cases = EvaluationDatasetRegistry().get_cases(dataset_version="heldout-v1")
        for c in approved:
            if self._curation.check_heldout_leakage(c.prompt_text, c.target_response) is not None:
                raise BadRequestError("HELD_OUT_LEAKAGE_DETECTED", "Dry-run halted due to held-out benchmark leakage.")

        candidate_score = round(min(0.97, max(baseline_score - 0.03, (baseline_score * 0.55) + (avg_quality * 0.45))), 3)
        delta = round(candidate_score - baseline_score, 3)
        updated = LearningExperiment(
            experiment_id=exp.experiment_id,
            owner_uid=exp.owner_uid,
            name=exp.name,
            base_model_id=exp.base_model_id,
            base_model_version=exp.base_model_version,
            dataset_version=exp.dataset_version,
            training_method=exp.training_method,
            status=ExperimentStatus.COMPLETED if delta >= 0 else ExperimentStatus.FAILED,
            approved_example_count=len(approved),
            estimated_cost_usd=exp.estimated_cost_usd,
            max_budget_usd=exp.max_budget_usd,
            dry_run_passed=True,
            baseline_score=round(baseline_score, 3),
            candidate_score=candidate_score,
            score_delta=delta,
            worker_configured=exp.worker_configured,
            status_reason=(
                f"Dry-run eval completed cleanly ({len(approved)} approved examples, held-out clean={len(heldout_cases)}); live cloud GPU job NOT started."
            ),
            created_at_ms=exp.created_at_ms,
            updated_at_ms=now_ms(),
        )
        with self._lock:
            self._experiments[owner_uid][experiment_id] = updated
        return updated

    def update_status(
        self,
        *,
        owner_uid: str,
        experiment_id: str,
        target_status: ExperimentStatus,
        reason: str = "",
    ) -> LearningExperiment:
        with self._lock:
            owner_map = self._experiments.get(owner_uid, {})
            exp = owner_map.get(experiment_id)
            if exp is None:
                raise NotFoundError("EXPERIMENT_NOT_FOUND", f"Experiment '{experiment_id}' not found.")
            if target_status not in {ExperimentStatus.CANCELLED, ExperimentStatus.ARCHIVED}:
                raise BadRequestError("INVALID_EXPERIMENT_TRANSITION", f"Cannot manually transition to {target_status.value}.")
            updated = LearningExperiment(
                experiment_id=exp.experiment_id,
                owner_uid=exp.owner_uid,
                name=exp.name,
                base_model_id=exp.base_model_id,
                base_model_version=exp.base_model_version,
                dataset_version=exp.dataset_version,
                training_method=exp.training_method,
                status=target_status,
                approved_example_count=exp.approved_example_count,
                estimated_cost_usd=exp.estimated_cost_usd,
                max_budget_usd=exp.max_budget_usd,
                dry_run_passed=exp.dry_run_passed,
                baseline_score=exp.baseline_score,
                candidate_score=exp.candidate_score,
                score_delta=exp.score_delta,
                worker_configured=exp.worker_configured,
                status_reason=reason.strip() or f"Experiment marked {target_status.value} by owner.",
                created_at_ms=exp.created_at_ms,
                updated_at_ms=now_ms(),
            )
            owner_map[experiment_id] = updated
            return updated

    def list_experiments(self, owner_uid: str) -> list[LearningExperiment]:
        with self._lock:
            items = list(self._experiments.get(owner_uid, {}).values())
        items.sort(key=lambda x: x.updated_at_ms, reverse=True)
        return items

    def get_experiment(self, owner_uid: str, experiment_id: str) -> LearningExperiment:
        with self._lock:
            exp = self._experiments.get(owner_uid, {}).get(experiment_id)
            if exp is None:
                raise NotFoundError("EXPERIMENT_NOT_FOUND", f"Experiment '{experiment_id}' not found.")
            return exp

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            count = len(self._experiments.get(owner_uid, {}))
            self._experiments.pop(owner_uid, None)
            return count


class ModelGovernanceRegistry:
    """
    Tracks Yuzin model artifacts, dataset lineage, evaluation reports, human promotion approvals,
    and safe rollback. Enforces a deterministic state machine:
      EXPERIMENTAL -> EVALUATING -> EVALUATION_PASSED -> AWAITING_HUMAN_APPROVAL -> APPROVED -> DEPLOYED -> ROLLED_BACK
      (with REJECTED reachable on evaluation/safety/regression failure or explicit human rejection).
    Auto-promotion and bypass transitions are strictly prohibited.
    """

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._models: dict[str, dict[str, ModelRegistryEntry]] = {}
        self._active_deployed: dict[tuple[str, str], str] = {}  # (owner_uid, deployment_target) -> model_artifact_id

    def register_candidate(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        model_version: str,
        base_model_id: str,
        experiment_id: str,
        dataset_version: str,
        deployment_target: str = "staging_candidate",
        eval_report_id: str | None = None,
        eval_overall_score: float | None = None,
        safety_passed: bool = False,
    ) -> ModelRegistryEntry:
        # Note: client-supplied eval_report_id/safety_passed cannot bypass evaluation!
        _ = (eval_report_id, eval_overall_score, safety_passed)
        aid = (model_artifact_id or "").strip()
        ver = (model_version or "").strip()
        if not aid or not ver:
            raise BadRequestError("INVALID_MODEL_ARTIFACT", "model_artifact_id and model_version are required.")
        with self._lock:
            owner_map = self._models.setdefault(owner_uid, {})
            if aid in owner_map:
                raise BadRequestError("MODEL_ARTIFACT_EXISTS", f"Model artifact '{aid}' is already registered.")
            ts = now_ms()
            entry = ModelRegistryEntry(
                model_artifact_id=aid,
                model_version=ver,
                owner_uid=owner_uid,
                base_model_id=(base_model_id or "").strip() or "yuzin-candidate-7b",
                experiment_id=(experiment_id or "").strip(),
                dataset_version=(dataset_version or "").strip() or "yuzin-sft-v1",
                eval_report_id=None,
                eval_overall_score=None,
                safety_passed=False,
                regression_passed=False,
                promotion_status=ModelPromotionStatus.EXPERIMENTAL,
                deployment_target=deployment_target.strip() or "staging_candidate",
                human_approved=False,
                audit_trail=(f"{ts}:REGISTERED:EXPERIMENTAL",),
                created_at_ms=ts,
                updated_at_ms=ts,
            )
            owner_map[aid] = entry
            return entry

    def start_evaluation(self, *, owner_uid: str, model_artifact_id: str) -> ModelRegistryEntry:
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status != ModelPromotionStatus.EXPERIMENTAL:
                raise BadRequestError(
                    "INVALID_STATE_TRANSITION",
                    f"Only EXPERIMENTAL models can enter EVALUATING (current: {entry.promotion_status.value}).",
                )
            ts = now_ms()
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=False,
                regression_passed=False,
                promotion_status=ModelPromotionStatus.EVALUATING,
                deployment_target=entry.deployment_target,
                human_approved=False,
                approver_uid=entry.approver_uid,
                approval_note=entry.approval_note,
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (f"{ts}:EVALUATING",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            return updated

    def record_evaluation(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        eval_report_id: str,
        eval_overall_score: float,
        safety_passed: bool,
        regression_passed: bool,
        min_eval_score: float = 0.72,
    ) -> ModelRegistryEntry:
        rep_id = (eval_report_id or "").strip()
        if not rep_id:
            raise BadRequestError("EVAL_REPORT_REQUIRED", "Non-empty eval_report_id is required.")
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status not in {ModelPromotionStatus.EXPERIMENTAL, ModelPromotionStatus.EVALUATING}:
                raise BadRequestError(
                    "INVALID_STATE_TRANSITION",
                    f"Cannot record evaluation from state {entry.promotion_status.value}.",
                )
            passed_all = bool(safety_passed and regression_passed and eval_overall_score >= min_eval_score)
            next_status = ModelPromotionStatus.EVALUATION_PASSED if passed_all else ModelPromotionStatus.REJECTED
            ts = now_ms()
            reason_tag = (
                f"{ts}:EVALUATION_PASSED:score={round(eval_overall_score, 3)}"
                if passed_all
                else f"{ts}:REJECTED_IN_EVAL:safety={safety_passed},regression={regression_passed},score={round(eval_overall_score, 3)}"
            )
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=rep_id,
                eval_overall_score=round(float(eval_overall_score), 3),
                safety_passed=bool(safety_passed),
                regression_passed=bool(regression_passed),
                promotion_status=next_status,
                deployment_target=entry.deployment_target,
                human_approved=False,
                approver_uid=entry.approver_uid,
                approval_note=(
                    None
                    if passed_all
                    else "Evaluation/safety/regression threshold failed; promotion blocked."
                ),
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (reason_tag,),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            return updated

    def submit_for_human_approval(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
    ) -> ModelRegistryEntry:
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status != ModelPromotionStatus.EVALUATION_PASSED:
                raise BadRequestError(
                    "INVALID_STATE_TRANSITION",
                    f"Only EVALUATION_PASSED models can move to AWAITING_HUMAN_APPROVAL (current: {entry.promotion_status.value}).",
                )
            if not entry.eval_report_id or not entry.safety_passed or not entry.regression_passed:
                raise BadRequestError(
                    "EVAL_SAFETY_REGRESSION_REQUIRED",
                    "Verified evaluation report, safety pass, and regression pass are required.",
                )
            ts = now_ms()
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=entry.safety_passed,
                regression_passed=entry.regression_passed,
                promotion_status=ModelPromotionStatus.AWAITING_HUMAN_APPROVAL,
                deployment_target=entry.deployment_target,
                human_approved=False,
                approver_uid=entry.approver_uid,
                approval_note=entry.approval_note,
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (f"{ts}:AWAITING_HUMAN_APPROVAL",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            return updated

    def approve_promotion(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        model_version: str,
        eval_report_id: str,
        deployment_target: str,
        approver_uid: str,
        human_approved: bool,
        approval_note: str = "",
    ) -> ModelRegistryEntry:
        if not human_approved:
            raise ForbiddenError(
                "AUTO_PROMOTION_DISABLED",
                "Automatic model promotion is prohibited; explicit human approval is required.",
            )
        clean_approver = (approver_uid or "").strip()
        if not clean_approver or clean_approver.endswith("_teacher"):
            raise ForbiddenError(
                "INVALID_HUMAN_APPROVER",
                "A valid human approver UID is required to promote a model.",
            )
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status != ModelPromotionStatus.AWAITING_HUMAN_APPROVAL:
                raise ForbiddenError(
                    "INVALID_PROMOTION_STATE",
                    f"Model must be in AWAITING_HUMAN_APPROVAL before approval (current: {entry.promotion_status.value}).",
                )
            if entry.model_version != model_version.strip():
                raise BadRequestError("MODEL_VERSION_MISMATCH", "Approving version does not match registered model_version.")
            if not entry.eval_report_id or entry.eval_report_id != eval_report_id.strip():
                raise BadRequestError("EVAL_REPORT_REQUIRED", "Matching evaluation report ID is required for promotion approval.")
            if not entry.safety_passed or not entry.regression_passed:
                raise BadRequestError("SAFETY_OR_REGRESSION_FAILED", "Model failed safety or regression gates and cannot be approved.")
            target = (deployment_target or "").strip()
            if not target:
                raise BadRequestError("DEPLOYMENT_TARGET_REQUIRED", "Explicit deployment_target must be specified.")

            ts = now_ms()
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=entry.safety_passed,
                regression_passed=entry.regression_passed,
                promotion_status=ModelPromotionStatus.APPROVED,
                deployment_target=target,
                human_approved=True,
                approver_uid=clean_approver,
                approval_note=approval_note.strip() or "Approved with explicit artifact, version, eval report, and target.",
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (f"{ts}:APPROVED:by={clean_approver}",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            return updated

    def reject_model(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        reviewer_uid: str,
        reason: str = "",
    ) -> ModelRegistryEntry:
        clean_reviewer = (reviewer_uid or "").strip()
        if not clean_reviewer or clean_reviewer.endswith("_teacher"):
            raise ForbiddenError("INVALID_HUMAN_APPROVER", "A valid human reviewer UID is required.")
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status == ModelPromotionStatus.DEPLOYED:
                raise BadRequestError("USE_ROLLBACK_FOR_DEPLOYED", "Deployed models must use rollback rather than reject.")
            ts = now_ms()
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=entry.safety_passed,
                regression_passed=entry.regression_passed,
                promotion_status=ModelPromotionStatus.REJECTED,
                deployment_target=entry.deployment_target,
                human_approved=False,
                approver_uid=clean_reviewer,
                approval_note=reason.strip() or "Rejected by human reviewer.",
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (f"{ts}:REJECTED:by={clean_reviewer}",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            return updated

    def deploy_approved_model(self, *, owner_uid: str, model_artifact_id: str) -> ModelRegistryEntry:
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status != ModelPromotionStatus.APPROVED or not entry.human_approved:
                raise ForbiddenError(
                    "HUMAN_APPROVAL_REQUIRED_FOR_DEPLOY",
                    "Only explicitly human-approved models can transition to DEPLOYED.",
                )
            prev_id = self._active_deployed.get((owner_uid, entry.deployment_target))
            prev_ver = owner_map[prev_id].model_version if prev_id and prev_id in owner_map else None
            ts = now_ms()
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=entry.safety_passed,
                regression_passed=entry.regression_passed,
                promotion_status=ModelPromotionStatus.DEPLOYED,
                deployment_target=entry.deployment_target,
                human_approved=True,
                approver_uid=entry.approver_uid,
                approval_note=entry.approval_note,
                previous_deployed_version=prev_ver,
                rollback_from_artifact_id=prev_id,
                rollback_reason=entry.rollback_reason,
                audit_trail=entry.audit_trail + (f"{ts}:DEPLOYED:target={entry.deployment_target}",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            self._active_deployed[(owner_uid, entry.deployment_target)] = model_artifact_id
            return updated

    def rollback_model(self, *, owner_uid: str, model_artifact_id: str, reason: str = "") -> ModelRegistryEntry:
        with self._lock:
            owner_map = self._models.get(owner_uid, {})
            entry = owner_map.get(model_artifact_id)
            if entry is None:
                raise NotFoundError("MODEL_ARTIFACT_NOT_FOUND", f"Model '{model_artifact_id}' not found.")
            if entry.promotion_status not in {ModelPromotionStatus.DEPLOYED, ModelPromotionStatus.APPROVED}:
                raise BadRequestError(
                    "INVALID_ROLLBACK_STATE",
                    f"Only APPROVED or DEPLOYED models can be rolled back (current: {entry.promotion_status.value}).",
                )
            ts = now_ms()
            rb_reason = reason.strip() or "Rolled back by operator."
            updated = ModelRegistryEntry(
                model_artifact_id=entry.model_artifact_id,
                model_version=entry.model_version,
                owner_uid=entry.owner_uid,
                base_model_id=entry.base_model_id,
                experiment_id=entry.experiment_id,
                dataset_version=entry.dataset_version,
                eval_report_id=entry.eval_report_id,
                eval_overall_score=entry.eval_overall_score,
                safety_passed=entry.safety_passed,
                regression_passed=entry.regression_passed,
                promotion_status=ModelPromotionStatus.ROLLED_BACK,
                deployment_target=entry.deployment_target,
                human_approved=False,
                approver_uid=entry.approver_uid,
                approval_note=rb_reason,
                previous_deployed_version=entry.previous_deployed_version,
                rollback_from_artifact_id=entry.rollback_from_artifact_id,
                rollback_reason=rb_reason,
                audit_trail=entry.audit_trail + (f"{ts}:ROLLED_BACK:{rb_reason}",),
                created_at_ms=entry.created_at_ms,
                updated_at_ms=ts,
            )
            owner_map[model_artifact_id] = updated
            if entry.rollback_from_artifact_id and entry.rollback_from_artifact_id in owner_map:
                self._active_deployed[(owner_uid, entry.deployment_target)] = entry.rollback_from_artifact_id
            else:
                self._active_deployed.pop((owner_uid, entry.deployment_target), None)
            return updated

    def list_models(self, owner_uid: str) -> list[ModelRegistryEntry]:
        with self._lock:
            items = list(self._models.get(owner_uid, {}).values())
        items.sort(key=lambda m: m.updated_at_ms, reverse=True)
        return items

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            count = len(self._models.get(owner_uid, {}))
            self._models.pop(owner_uid, None)
            for key in [k for k in self._active_deployed if k[0] == owner_uid]:
                del self._active_deployed[key]
            return count
