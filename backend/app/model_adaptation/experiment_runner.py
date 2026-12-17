from __future__ import annotations

import threading
from typing import Any
import uuid

from app.core.errors import BadRequestError, ForbiddenError, NotFoundError
from app.model_adaptation.dataset_pipeline import AdaptationDatasetPipeline
from app.model_adaptation.hardware_cost import HardwareAndCostEngine
from app.model_adaptation.model_catalog import OpenModelCatalog
from app.model_adaptation.models import (
    AdaptationStrategyType,
    ControlledExperimentRecord,
    ControlledExperimentStatus,
    HardwareFeasibilityClass,
)
from app.teacher_council.models import now_ms

_FORBIDDEN_APPROVERS = frozenset({"openai_teacher", "claude_teacher", "groq_teacher", "auto_scheduler"})


class ControlledExperimentManager:
    """
    Phase 39 Controlled Experiment Manager enforcing the 12-state experiment lifecycle:
      DRAFT -> DATASET_VALIDATION -> READY_FOR_APPROVAL -> AWAITING_EXECUTION_APPROVAL ->
      APPROVED_FOR_EXECUTION -> RUNNING -> COMPLETED / FAILED / CANCELLED ->
      EVALUATING -> EVALUATION_PASSED / EVALUATION_FAILED.
    Safety guarantees:
    - Execution requires explicit human approval (`approve_execution`) before `RUNNING`.
    - Supports safe dry-run pipeline validation without faking weight updates.
    - Never launches paid cloud GPU instances automatically, exceeds budget/max_steps, or auto-retries.
    """

    def __init__(
        self,
        *,
        dataset_pipeline: AdaptationDatasetPipeline,
        model_catalog: OpenModelCatalog,
        hardware_cost: HardwareAndCostEngine,
    ) -> None:
        self._datasets = dataset_pipeline
        self._catalog = model_catalog
        self._hw_cost = hardware_cost
        self._lock = threading.Lock()
        self._experiments: dict[str, dict[str, ControlledExperimentRecord]] = {}

    def create_experiment(
        self,
        *,
        owner_uid: str,
        name: str,
        base_model_id: str,
        dataset_version: str = "yuzin-sft-v1",
        strategy: AdaptationStrategyType = AdaptationStrategyType.QLORA,
        max_budget_usd: float = 15.0,
        max_steps: int = 200,
        learning_rate: float = 2e-4,
        lora_rank: int = 16,
        epochs: int = 2,
    ) -> ControlledExperimentRecord:
        clean_name = (name or "").strip()
        if not clean_name:
            raise BadRequestError("INVALID_EXPERIMENT_NAME", "Experiment name is required.")
        if max_budget_usd < 0:
            raise BadRequestError("INVALID_BUDGET_CAP", "max_budget_usd must be non-negative.")
        if not 1 <= max_steps <= 2000:
            raise BadRequestError("INVALID_MAX_STEPS", "max_steps must be between 1 and 2000.")
        if not 4 <= lora_rank <= 128:
            raise BadRequestError("INVALID_LORA_RANK", "lora_rank must be between 4 and 128.")

        model = self._catalog.get_model(base_model_id)
        if strategy == AdaptationStrategyType.FULL_FINE_TUNING and not model.supports_full_ft:
            raise BadRequestError(
                "UNSUPPORTED_STRATEGY_FOR_MODEL",
                f"{model.display_name} prohibits full fine-tuning on single-node profiles; use QLoRA or LoRA.",
            )

        bundle = self._datasets.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=dataset_version)
        hw = self._hw_cost.assess_feasibility(
            model=model,
            strategy=strategy,
            example_count=max(1, bundle.train_count),
        )
        cost = self._hw_cost.estimate_costs(
            model=model,
            strategy=strategy,
            hardware=hw,
            example_count=max(1, bundle.train_count),
            epochs=epochs,
        )
        if cost.total_one_time_usd > max_budget_usd and strategy != AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING:
            raise BadRequestError(
                "EXPERIMENT_BUDGET_EXCEEDED",
                f"Estimated one-time cost (${cost.total_one_time_usd:.2f}) exceeds max_budget_usd (${max_budget_usd:.2f}).",
            )

        if bundle.train_count == 0 or bundle.validation_count == 0:
            initial_status = ControlledExperimentStatus.DRAFT
            init_log = (
                "Created in DRAFT: dataset requires at least 2 human-approved examples (train + validation split) before approval."
            )
        else:
            initial_status = ControlledExperimentStatus.AWAITING_EXECUTION_APPROVAL
            init_log = (
                f"Validated dataset '{bundle.dataset_version}' (train={bundle.train_count}, val={bundle.validation_count}, "
                f"sha={bundle.manifest_sha256[:12]}); awaiting explicit execution approval."
            )

        exec_mode = (
            "local_smoke_pending"
            if hw.feasibility_class == HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE
            else "dry_run_validation"
        )
        exp = ControlledExperimentRecord(
            experiment_id=f"exp39_{uuid.uuid4().hex[:10]}",
            owner_uid=owner_uid,
            name=clean_name,
            base_model_id=model.model_id,
            base_model_revision=model.immutable_revision,
            dataset_version=bundle.dataset_version,
            dataset_manifest_sha256=bundle.manifest_sha256,
            train_example_count=bundle.train_count,
            validation_example_count=bundle.validation_count,
            strategy=strategy,
            hyperparameters={
                "learning_rate": learning_rate,
                "lora_rank": lora_rank,
                "epochs": epochs,
                "max_steps": max_steps,
            },
            hardware_feasibility=hw.feasibility_class,
            cost_estimate=cost,
            max_budget_usd=max_budget_usd,
            max_steps=max_steps,
            status=initial_status,
            execution_mode=exec_mode,
            logs=(init_log,),
        )
        with self._lock:
            self._experiments.setdefault(owner_uid, {})[exp.experiment_id] = exp
        return exp

    def validate_dataset_and_stage_approval(self, *, owner_uid: str, experiment_id: str) -> ControlledExperimentRecord:
        exp = self.get_experiment(owner_uid, experiment_id)
        if exp.status in {ControlledExperimentStatus.CANCELLED, ControlledExperimentStatus.COMPLETED}:
            raise BadRequestError("EXPERIMENT_IMMUTABLE", f"Cannot re-stage experiment in {exp.status.value}.")
        bundle = self._datasets.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=exp.dataset_version)
        if bundle.train_count == 0 or bundle.validation_count == 0:
            updated = self._replace(
                exp,
                status=ControlledExperimentStatus.DATASET_VALIDATION,
                dataset_manifest_sha256=bundle.manifest_sha256,
                train_example_count=bundle.train_count,
                validation_example_count=bundle.validation_count,
                logs=exp.logs + ("DATASET_VALIDATION failed: need >=2 clean approved examples for train/val splits.",),
            )
            self._save(owner_uid, updated)
            raise BadRequestError(
                "INSUFFICIENT_APPROVED_SPLIT_DATA",
                "Need at least 2 human-approved examples (for train + validation split separation) before staging execution.",
            )
        updated = self._replace(
            exp,
            status=ControlledExperimentStatus.AWAITING_EXECUTION_APPROVAL,
            dataset_manifest_sha256=bundle.manifest_sha256,
            train_example_count=bundle.train_count,
            validation_example_count=bundle.validation_count,
            logs=exp.logs + ("DATASET_VALIDATION & READY_FOR_APPROVAL passed; moved to AWAITING_EXECUTION_APPROVAL.",),
        )
        return self._save(owner_uid, updated)

    def approve_execution(
        self,
        *,
        owner_uid: str,
        experiment_id: str,
        approver_uid: str,
        human_approved: bool,
    ) -> ControlledExperimentRecord:
        if not human_approved:
            raise ForbiddenError(
                "EXECUTION_APPROVAL_REQUIRED",
                "Explicit human_approved=true confirmation is required before running an experiment.",
            )
        clean_approver = (approver_uid or "").strip()
        if not clean_approver or clean_approver in _FORBIDDEN_APPROVERS or clean_approver.endswith("_teacher"):
            raise ForbiddenError(
                "INVALID_HUMAN_APPROVER",
                "Execution approval must come from a verified human operator UID.",
            )
        exp = self.get_experiment(owner_uid, experiment_id)
        if exp.status not in {
            ControlledExperimentStatus.READY_FOR_APPROVAL,
            ControlledExperimentStatus.AWAITING_EXECUTION_APPROVAL,
        }:
            raise BadRequestError(
                "INVALID_EXPERIMENT_STATE",
                f"Experiment must be AWAITING_EXECUTION_APPROVAL (current: {exp.status.value}).",
            )
        updated = self._replace(
            exp,
            status=ControlledExperimentStatus.APPROVED_FOR_EXECUTION,
            execution_approved=True,
            execution_approver_uid=clean_approver,
            logs=exp.logs + (f"Execution approved by human operator '{clean_approver}'.",),
        )
        return self._save(owner_uid, updated)

    def run_controlled_execution(
        self,
        *,
        owner_uid: str,
        experiment_id: str,
        allow_dry_run_only: bool = True,
    ) -> ControlledExperimentRecord:
        exp = self.get_experiment(owner_uid, experiment_id)
        if exp.status == ControlledExperimentStatus.CANCELLED:
            raise BadRequestError("EXPERIMENT_CANCELLED", "Cancelled experiment cannot be executed.")
        if not exp.execution_approved or exp.status != ControlledExperimentStatus.APPROVED_FOR_EXECUTION:
            raise ForbiddenError(
                "EXECUTION_APPROVAL_REQUIRED",
                "Experiment cannot enter RUNNING without prior human execution approval (APPROVED_FOR_EXECUTION).",
            )
        if exp.cost_estimate.total_one_time_usd > exp.max_budget_usd and exp.strategy != AdaptationStrategyType.RAG_INSTEAD_OF_FINE_TUNING:
            failed = self._replace(
                exp,
                status=ControlledExperimentStatus.FAILED,
                failure_reason="Cost estimate exceeds max_budget_usd; aborted without auto-retry.",
                logs=exp.logs + ("RUNNING aborted: budget cap exceeded.",),
            )
            return self._save(owner_uid, failed)

        running = self._replace(
            exp,
            status=ControlledExperimentStatus.RUNNING,
            logs=exp.logs + (f"Entered RUNNING (mode={'dry_run_validation' if allow_dry_run_only else exp.execution_mode}).",),
        )
        self._save(owner_uid, running)

        if not allow_dry_run_only and exp.hardware_feasibility != HardwareFeasibilityClass.LOCAL_EXECUTION_AVAILABLE:
            failed = self._replace(
                running,
                status=ControlledExperimentStatus.FAILED,
                failure_reason=(
                    f"Real weight training blocked: hardware feasibility is {exp.hardware_feasibility.value} "
                    "and unattended cloud GPU launch is disabled."
                ),
                logs=running.logs + ("FAILED: Local GPU/PEFT stack unavailable; zero auto-retries.",),
            )
            return self._save(owner_uid, failed)

        bundle = self._datasets.prepare_dataset_bundle(owner_uid=owner_uid, dataset_version=exp.dataset_version)
        if bundle.manifest_sha256 != exp.dataset_manifest_sha256:
            failed = self._replace(
                running,
                status=ControlledExperimentStatus.FAILED,
                failure_reason="Dataset manifest checksum changed since staging; execution halted cleanly.",
                logs=running.logs + ("FAILED: Dataset manifest integrity mismatch.",),
            )
            return self._save(owner_uid, failed)

        ckpt_name = f"dryrun_plan_{exp.experiment_id}_step{min(exp.max_steps, max(1, bundle.train_count))}"
        completed = self._replace(
            running,
            status=ControlledExperimentStatus.COMPLETED,
            execution_mode="dry_run_validation",
            checkpoints=running.checkpoints + (ckpt_name,),
            logs=running.logs + (
                f"COMPLETED dry-run validation on {bundle.train_count} train / {bundle.validation_count} val examples; no real weights updated.",
            ),
        )
        return self._save(owner_uid, completed)

    def mark_evaluation_result(
        self,
        *,
        owner_uid: str,
        experiment_id: str,
        eval_report_id: str,
        baseline_score: float,
        candidate_score: float,
        passed_gate: bool,
    ) -> ControlledExperimentRecord:
        exp = self.get_experiment(owner_uid, experiment_id)
        if exp.status not in {ControlledExperimentStatus.COMPLETED, ControlledExperimentStatus.EVALUATING}:
            raise BadRequestError(
                "INVALID_EXPERIMENT_STATE",
                f"Experiment must be COMPLETED before recording evaluation (current: {exp.status.value}).",
            )
        eval_state = (
            ControlledExperimentStatus.EVALUATION_PASSED
            if passed_gate
            else ControlledExperimentStatus.EVALUATION_FAILED
        )
        updated = self._replace(
            exp,
            status=eval_state,
            eval_report_id=eval_report_id,
            baseline_overall_score=round(baseline_score, 4),
            candidate_overall_score=round(candidate_score, 4),
            logs=exp.logs + (f"Evaluation {eval_state.value} (report={eval_report_id}).",),
        )
        return self._save(owner_uid, updated)

    def cancel_experiment(self, *, owner_uid: str, experiment_id: str, reason: str = "") -> ControlledExperimentRecord:
        exp = self.get_experiment(owner_uid, experiment_id)
        if exp.status == ControlledExperimentStatus.CANCELLED:
            return exp
        updated = self._replace(
            exp,
            status=ControlledExperimentStatus.CANCELLED,
            failure_reason=reason.strip() or "Cancelled by owner.",
            logs=exp.logs + (f"CANCELLED: {reason.strip() or 'Cancelled by owner.'}",),
        )
        return self._save(owner_uid, updated)

    def list_experiments(self, owner_uid: str) -> list[ControlledExperimentRecord]:
        with self._lock:
            items = list(self._experiments.get(owner_uid, {}).values())
        items.sort(key=lambda e: e.updated_at_ms, reverse=True)
        return items

    def get_experiment(self, owner_uid: str, experiment_id: str) -> ControlledExperimentRecord:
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

    def _save(self, owner_uid: str, record: ControlledExperimentRecord) -> ControlledExperimentRecord:
        with self._lock:
            self._experiments.setdefault(owner_uid, {})[record.experiment_id] = record
        return record

    @staticmethod
    def _replace(exp: ControlledExperimentRecord, **changes: Any) -> ControlledExperimentRecord:
        data = {
            "experiment_id": exp.experiment_id,
            "owner_uid": exp.owner_uid,
            "name": exp.name,
            "base_model_id": exp.base_model_id,
            "base_model_revision": exp.base_model_revision,
            "dataset_version": exp.dataset_version,
            "dataset_manifest_sha256": exp.dataset_manifest_sha256,
            "train_example_count": exp.train_example_count,
            "validation_example_count": exp.validation_example_count,
            "strategy": exp.strategy,
            "hyperparameters": exp.hyperparameters,
            "hardware_feasibility": exp.hardware_feasibility,
            "cost_estimate": exp.cost_estimate,
            "max_budget_usd": exp.max_budget_usd,
            "max_steps": exp.max_steps,
            "status": exp.status,
            "execution_mode": exp.execution_mode,
            "execution_approved": exp.execution_approved,
            "execution_approver_uid": exp.execution_approver_uid,
            "eval_report_id": exp.eval_report_id,
            "baseline_overall_score": exp.baseline_overall_score,
            "candidate_overall_score": exp.candidate_overall_score,
            "checkpoints": exp.checkpoints,
            "logs": exp.logs,
            "failure_reason": exp.failure_reason,
            "created_at_ms": exp.created_at_ms,
            "updated_at_ms": now_ms(),
        }
        data.update(changes)
        return ControlledExperimentRecord(**data)
