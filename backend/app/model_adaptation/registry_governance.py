from __future__ import annotations

import hashlib
import re
import threading
from typing import Any

from app.core.errors import BadRequestError, ForbiddenError, NotFoundError
from app.model_adaptation.model_catalog import OpenModelCatalog
from app.model_adaptation.models import (
    AdaptationEvalComparisonReport,
    CandidateArtifactSpec,
    ControlledExperimentRecord,
)
from app.teacher_council.experiments import ModelGovernanceRegistry
from app.teacher_council.models import ModelPromotionStatus, now_ms

_SHA256_RE = re.compile(r"^[a-fA-F0-9]{64}$")


class AdaptationCandidateRegistry:
    """
    Phase 39 Candidate Model Registry layering rich provenance, artifact SHA-256 checksum
    validation, license metadata, and known limitations onto Phase 38.1's `ModelGovernanceRegistry`.
    Preserves all 8 lifecycle states (`EXPERIMENTAL`, `EVALUATING`, `EVALUATION_PASSED`,
    `AWAITING_HUMAN_APPROVAL`, `APPROVED`, `DEPLOYED`, `ROLLED_BACK`, `REJECTED`) and never
    automatically switches production chat models.
    """

    def __init__(
        self,
        *,
        governance_registry: ModelGovernanceRegistry,
        model_catalog: OpenModelCatalog,
    ) -> None:
        self._gov = governance_registry
        self._catalog = model_catalog
        self._lock = threading.Lock()
        self._metadata: dict[str, dict[str, CandidateArtifactSpec]] = {}

    @staticmethod
    def validate_sha256(checksum: str) -> str:
        clean = (checksum or "").strip().lower()
        if not _SHA256_RE.match(clean):
            raise BadRequestError(
                "INVALID_ARTIFACT_CHECKSUM",
                "artifact_sha256 must be a valid 64-character hexadecimal SHA-256 digest.",
            )
        return clean

    @staticmethod
    def compute_payload_sha256(payload: bytes) -> str:
        return hashlib.sha256(payload).hexdigest()

    def register_candidate(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        model_version: str,
        experiment: ControlledExperimentRecord,
        artifact_sha256: str,
        deployment_target: str = "staging_candidate",
        known_limitations: tuple[str, ...] = (),
        rollback_target_artifact_id: str | None = None,
    ) -> CandidateArtifactSpec:
        clean_sha = self.validate_sha256(artifact_sha256)
        base_spec = self._catalog.get_model(experiment.base_model_id)
        gov_entry = self._gov.register_candidate(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
            model_version=model_version,
            base_model_id=experiment.base_model_id,
            experiment_id=experiment.experiment_id,
            dataset_version=experiment.dataset_version,
            deployment_target=deployment_target,
        )
        combined_limits = tuple(dict.fromkeys(base_spec.known_limitations + tuple(known_limitations)))
        spec = CandidateArtifactSpec(
            model_artifact_id=gov_entry.model_artifact_id,
            owner_uid=owner_uid,
            model_version=gov_entry.model_version,
            base_model_id=experiment.base_model_id,
            base_model_revision=experiment.base_model_revision,
            experiment_id=experiment.experiment_id,
            dataset_version=experiment.dataset_version,
            dataset_manifest_sha256=experiment.dataset_manifest_sha256,
            training_config={
                "strategy": experiment.strategy.value,
                **experiment.hyperparameters,
            },
            artifact_sha256=clean_sha,
            checksum_verified=True,
            license_id=base_spec.license_id,
            commercial_use_allowed=base_spec.commercial_use_allowed,
            known_limitations=combined_limits,
            rollback_target_artifact_id=rollback_target_artifact_id,
            eval_report_id=None,
            promotion_status=gov_entry.promotion_status,
            deployment_target=gov_entry.deployment_target,
            human_approved=False,
            approver_uid=None,
            audit_trail=gov_entry.audit_trail,
            created_at_ms=gov_entry.created_at_ms,
            updated_at_ms=gov_entry.updated_at_ms,
        )
        with self._lock:
            self._metadata.setdefault(owner_uid, {})[spec.model_artifact_id] = spec
        return spec

    def verify_artifact_checksum(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        observed_sha256: str,
    ) -> dict[str, Any]:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        observed = self.validate_sha256(observed_sha256)
        matched = observed == spec.artifact_sha256
        if not matched:
            raise ForbiddenError(
                "ARTIFACT_CHECKSUM_MISMATCH",
                "Observed artifact SHA-256 does not match registered immutable digest; promotion blocked.",
            )
        return {
            "model_artifact_id": spec.model_artifact_id,
            "verified": True,
            "artifact_sha256": spec.artifact_sha256,
        }

    def record_evaluation_report(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        report: AdaptationEvalComparisonReport,
    ) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        self._gov.start_evaluation(owner_uid=owner_uid, model_artifact_id=model_artifact_id)
        gov_entry = self._gov.record_evaluation(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
            eval_report_id=report.report_id,
            eval_overall_score=report.candidate_overall,
            safety_passed=not report.safety_regression_detected,
            regression_passed=not report.general_regression_detected,
        )
        return self._sync_from_gov(owner_uid, spec, gov_entry)

    def submit_for_human_approval(self, *, owner_uid: str, model_artifact_id: str) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        gov_entry = self._gov.submit_for_human_approval(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
        )
        return self._sync_from_gov(owner_uid, spec, gov_entry)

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
        observed_artifact_sha256: str | None = None,
    ) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        if not spec.checksum_verified:
            raise ForbiddenError("UNVERIFIED_ARTIFACT_CHECKSUM", "Artifact checksum must be verified prior to approval.")
        if observed_artifact_sha256 is not None:
            self.verify_artifact_checksum(
                owner_uid=owner_uid,
                model_artifact_id=model_artifact_id,
                observed_sha256=observed_artifact_sha256,
            )
        gov_entry = self._gov.approve_promotion(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
            model_version=model_version,
            eval_report_id=eval_report_id,
            deployment_target=deployment_target,
            approver_uid=approver_uid,
            human_approved=human_approved,
            approval_note=approval_note,
        )
        return self._sync_from_gov(owner_uid, spec, gov_entry)

    def deploy_approved_candidate(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        allow_non_commercial: bool = False,
    ) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        if (
            spec.deployment_target == "production"
            and not spec.commercial_use_allowed
            and not allow_non_commercial
        ):
            raise ForbiddenError(
                "COMMERCIAL_LICENSE_BLOCKED",
                f"Model license '{spec.license_id}' prohibits unapproved commercial production deployment.",
            )
        gov_entry = self._gov.deploy_approved_model(owner_uid=owner_uid, model_artifact_id=model_artifact_id)
        return self._sync_from_gov(owner_uid, spec, gov_entry)

    def reject_candidate(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        reviewer_uid: str,
        reason: str = "",
    ) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        gov_entry = self._gov.reject_model(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
            reviewer_uid=reviewer_uid,
            reason=reason,
        )
        return self._sync_from_gov(owner_uid, spec, gov_entry)

    def rollback_candidate(
        self,
        *,
        owner_uid: str,
        model_artifact_id: str,
        reason: str = "",
    ) -> CandidateArtifactSpec:
        spec = self.get_candidate(owner_uid, model_artifact_id)
        gov_entry = self._gov.rollback_model(
            owner_uid=owner_uid,
            model_artifact_id=model_artifact_id,
            reason=reason,
        )
        return self._sync_from_gov(owner_uid, spec, gov_entry)

    def list_candidates(self, owner_uid: str) -> list[CandidateArtifactSpec]:
        with self._lock:
            items = list(self._metadata.get(owner_uid, {}).values())
        items.sort(key=lambda c: c.updated_at_ms, reverse=True)
        return items

    def get_candidate(self, owner_uid: str, model_artifact_id: str) -> CandidateArtifactSpec:
        with self._lock:
            spec = self._metadata.get(owner_uid, {}).get(model_artifact_id)
            if spec is None:
                raise NotFoundError("CANDIDATE_MODEL_NOT_FOUND", f"Candidate model '{model_artifact_id}' not found.")
            return spec

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            count = len(self._metadata.get(owner_uid, {}))
            self._metadata.pop(owner_uid, None)
            return count

    def _sync_from_gov(
        self,
        owner_uid: str,
        spec: CandidateArtifactSpec,
        gov_entry: Any,
    ) -> CandidateArtifactSpec:
        updated = CandidateArtifactSpec(
            model_artifact_id=spec.model_artifact_id,
            owner_uid=spec.owner_uid,
            model_version=spec.model_version,
            base_model_id=spec.base_model_id,
            base_model_revision=spec.base_model_revision,
            experiment_id=spec.experiment_id,
            dataset_version=spec.dataset_version,
            dataset_manifest_sha256=spec.dataset_manifest_sha256,
            training_config=spec.training_config,
            artifact_sha256=spec.artifact_sha256,
            checksum_verified=spec.checksum_verified,
            license_id=spec.license_id,
            commercial_use_allowed=spec.commercial_use_allowed,
            known_limitations=spec.known_limitations,
            rollback_target_artifact_id=gov_entry.rollback_from_artifact_id or spec.rollback_target_artifact_id,
            eval_report_id=gov_entry.eval_report_id or spec.eval_report_id,
            promotion_status=ModelPromotionStatus(gov_entry.promotion_status.value),
            deployment_target=gov_entry.deployment_target,
            human_approved=gov_entry.human_approved,
            approver_uid=gov_entry.approver_uid,
            audit_trail=gov_entry.audit_trail,
            created_at_ms=spec.created_at_ms,
            updated_at_ms=now_ms(),
        )
        with self._lock:
            self._metadata.setdefault(owner_uid, {})[spec.model_artifact_id] = updated
        return updated
