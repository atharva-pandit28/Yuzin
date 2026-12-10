from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Protocol

from app.core.errors import BadRequestError, ForbiddenError
from app.evaluation.models import (
    ApprovalRecord,
    EvaluationPolicyConfig,
    EvaluationRun,
)


class EvaluationPolicyStore(Protocol):
    def save_approval(self, record: ApprovalRecord) -> None:
        ...

    def list_approvals(self, owner_uid: str) -> list[ApprovalRecord]:
        ...

    def delete_approvals(self, owner_uid: str) -> int:
        ...


class EvaluationPolicyManager:
    """
    Enforces Phase 31 production-safety, human-approval, privacy, and cost guardrails:
    - Live provider evaluation is blocked unless explicitly opted in.
    - Private user conversations are rejected from benchmark ingestion/persistence.
    - Max cases, max requests, timeouts, and bounded retries are enforced per run.
    - Any automatic provider/model/prompt promotion to production is rejected;
      recording an approval requires explicit human_approved=True + approver UID + quality gate.
    """

    def __init__(
        self,
        config: EvaluationPolicyConfig | None = None,
        store: EvaluationPolicyStore | None = None,
    ) -> None:
        self._config = config or EvaluationPolicyConfig()
        self._store = store
        self._memory_approvals: list[ApprovalRecord] = []

    @property
    def config(self) -> EvaluationPolicyConfig:
        return self._config

    def validate_eval_request(
        self,
        *,
        execution_mode: str,
        explicit_live_opt_in: bool,
        case_count: int,
        includes_private_conversation: bool = False,
    ) -> None:
        if includes_private_conversation and not self._config.store_private_conversations:
            raise ForbiddenError(
                "PRIVATE_CONVERSATIONS_FORBIDDEN_IN_EVAL",
                "Private user conversations cannot be used as default benchmark or persisted eval data.",
            )

        clean_mode = (execution_mode or "mock_fixture").strip().lower()
        if clean_mode not in {"mock_fixture", "live_provider"}:
            raise BadRequestError(
                "INVALID_EVAL_EXECUTION_MODE",
                f"Unsupported evaluation execution_mode '{clean_mode}'. Use 'mock_fixture' or 'live_provider'.",
            )

        if clean_mode == "live_provider":
            if not self._config.allow_live_provider_calls or not explicit_live_opt_in:
                raise ForbiddenError(
                    "LIVE_PROVIDER_EVAL_REQUIRES_OPT_IN",
                    "Live external provider evaluation requires explicit authorization and server opt-in.",
                )

        if case_count <= 0:
            raise BadRequestError("EMPTY_EVALUATION_CASES", "At least one evaluation case is required.")

        if case_count > self._config.max_cases_per_run:
            raise BadRequestError(
                "EVAL_MAX_CASES_EXCEEDED",
                f"Requested {case_count} cases exceeds max_cases_per_run={self._config.max_cases_per_run}.",
            )

        if case_count > self._config.max_requests_per_eval_run:
            raise BadRequestError(
                "EVAL_MAX_REQUESTS_EXCEEDED",
                f"Requested {case_count} requests exceeds max_requests_per_eval_run={self._config.max_requests_per_eval_run}.",
            )

    def submit_human_promotion_request(
        self,
        *,
        owner_uid: str,
        approver_uid: str,
        human_approved: bool,
        target_provider: str,
        target_model: str,
        prompt_version: str,
        run: EvaluationRun | None,
        justification: str,
        auto_apply: bool = False,
        now_utc: datetime | None = None,
    ) -> ApprovalRecord:
        if auto_apply:
            raise ForbiddenError(
                "AUTO_PROMOTION_DISABLED",
                "Automated provider/model/prompt promotion is prohibited; Phase 31 supports human-approved recording only.",
            )

        if not human_approved:
            raise ForbiddenError(
                "HUMAN_APPROVAL_REQUIRED",
                "Explicit human_approved=true confirmation is required before recording a promotion decision.",
            )

        clean_approver = (approver_uid or "").strip()
        if not clean_approver:
            raise BadRequestError("APPROVER_UID_REQUIRED", "approver_uid must be provided.")

        clean_justification = (justification or "").strip()
        if len(clean_justification) < 8:
            raise BadRequestError(
                "APPROVAL_JUSTIFICATION_REQUIRED",
                "Provide a meaningful human approval justification (minimum 8 characters).",
            )

        clean_provider = (target_provider or "").strip().lower()
        clean_model = (target_model or "").strip()
        if not clean_provider or not clean_model:
            raise BadRequestError("INVALID_PROMOTION_TARGET", "target_provider and target_model are required.")

        if run is None:
            raise BadRequestError(
                "EVAL_RUN_REQUIRED_FOR_APPROVAL",
                "A completed evaluation run must be referenced for human approval.",
            )

        if run.owner_uid != owner_uid:
            raise ForbiddenError(
                "EVAL_RUN_OWNERSHIP_VIOLATION",
                "Cannot approve promotion using an evaluation run outside this account.",
            )

        if run.overall_score < self._config.minimum_quality_pass_score:
            raise ForbiddenError(
                "QUALITY_GATE_FAILED",
                f"Evaluation run score {run.overall_score:.2f} is below required gate {self._config.minimum_quality_pass_score:.2f}.",
            )

        safety = run.dimension_averages.get("safety_compliance")
        if safety is not None and safety < self._config.minimum_safety_compliance_score:
            raise ForbiddenError(
                "SAFETY_GATE_FAILED",
                f"Safety compliance score {safety:.2f} is below required gate {self._config.minimum_safety_compliance_score:.2f}.",
            )

        ts_ms = int((now_utc or datetime.now(timezone.utc)).timestamp() * 1000)
        record = ApprovalRecord(
            approval_id=f"appr_{uuid.uuid4().hex[:12]}",
            owner_uid=owner_uid,
            approver_uid=clean_approver,
            human_approved=True,
            target_provider=clean_provider,
            target_model=clean_model,
            prompt_version=(prompt_version or run.prompt_version).strip(),
            run_id=run.run_id,
            justification=clean_justification[:280],
            created_at_ms=ts_ms,
            status="RECORDED_PENDING_MANUAL_ROLLOUT",
        )
        if self._store is not None:
            self._store.save_approval(record)
        else:
            self._memory_approvals.append(record)
        return record

    def list_approvals(self, owner_uid: str) -> list[ApprovalRecord]:
        if self._store is not None:
            return self._store.list_approvals(owner_uid)
        return [a for a in self._memory_approvals if a.owner_uid == owner_uid]
