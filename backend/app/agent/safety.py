from __future__ import annotations

from dataclasses import replace
import threading
import uuid
from typing import Any

from app.agent.models import (
    ActionRiskLevel,
    ConfirmationRequest,
    DEFAULT_CONFIRMATION_TTL_MS,
    TaskStep,
    ToolDefinition,
)
from app.core.errors import ForbiddenError


class ActionSafetyEngine:
    """
    Deterministic Action Safety & Approval Engine:
    - Risk tiers: LOW, MEDIUM, HIGH
    - Single-use confirmation tokens bound to owner_uid + task_id + step_id + action_fingerprint
    - Anti-stale, anti-reuse, anti-cross-account, and anti-model-self-approval guarantees
    - Immediate pre-execution revalidation
    """

    def __init__(self, confirmation_ttl_ms: int = DEFAULT_CONFIRMATION_TTL_MS) -> None:
        self._ttl_ms = confirmation_ttl_ms
        self._lock = threading.RLock()
        self._confirmations: dict[str, ConfirmationRequest] = {}
        self._medium_auto_approve_owners: set[str] = set()

    def set_owner_medium_policy(self, owner_uid: str, allow_medium_without_prompt: bool) -> None:
        with self._lock:
            if allow_medium_without_prompt:
                self._medium_auto_approve_owners.add(owner_uid)
            else:
                self._medium_auto_approve_owners.discard(owner_uid)

    def get_owner_medium_policy(self, owner_uid: str) -> bool:
        with self._lock:
            return owner_uid in self._medium_auto_approve_owners

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            self._medium_auto_approve_owners.discard(owner_uid)
            stale_ids = [cid for cid, req in self._confirmations.items() if req.owner_uid == owner_uid]
            for cid in stale_ids:
                del self._confirmations[cid]
            return len(stale_ids)

    def resolve_effective_risk(self, tool: ToolDefinition, arguments: dict[str, Any]) -> ActionRiskLevel:
        op = str(arguments.get("operation") or "").strip().upper()
        if tool.tool_id in {"note.manage", "task.manage", "reminder.manage"}:
            if op in {"DELETE", "CANCEL"}:
                return ActionRiskLevel.HIGH
            if op in {"LIST", "SEARCH", "CHECK"}:
                return ActionRiskLevel.LOW
            return ActionRiskLevel.MEDIUM
        return tool.risk_level

    def step_requires_confirmation(self, owner_uid: str, risk_level: ActionRiskLevel) -> bool:
        if risk_level == ActionRiskLevel.HIGH:
            return True
        if risk_level == ActionRiskLevel.MEDIUM:
            with self._lock:
                return owner_uid not in self._medium_auto_approve_owners
        return False

    def create_confirmation_request(
        self,
        *,
        owner_uid: str,
        task_id: str,
        step: TaskStep,
        now_ms: int,
    ) -> ConfirmationRequest:
        affected_target = (
            str(step.arguments.get("title") or "")
            or str(step.arguments.get("query") or "")
            or str(step.arguments.get("text") or "")[:64]
            or step.tool_id
        )
        reversible = step.risk_level != ActionRiskLevel.HIGH
        decline_effect = (
            "If declined, this step and any dependent downstream steps will be cancelled without modifying data."
        )
        req = ConfirmationRequest(
            confirmation_id=f"cnf_{uuid.uuid4().hex[:14]}",
            owner_uid=owner_uid,
            task_id=task_id,
            step_id=step.step_id,
            tool_id=step.tool_id,
            risk_level=step.risk_level,
            action_fingerprint=step.action_fingerprint(),
            action_summary=step.title,
            affected_target=affected_target,
            reversible=reversible,
            decline_effect=decline_effect,
            created_at_ms=now_ms,
            expires_at_ms=now_ms + self._ttl_ms,
        )
        with self._lock:
            self._confirmations[req.confirmation_id] = req
        return req

    def consume_confirmation(
        self,
        *,
        owner_uid: str,
        task_id: str,
        step: TaskStep,
        confirmation_id: str,
        approved: bool,
        approver_role: str = "user",
        proposed_by_model: bool = False,
        now_ms: int,
    ) -> ConfirmationRequest:
        if proposed_by_model or approver_role.strip().lower() != "user":
            raise ForbiddenError(
                "MODEL_SELF_APPROVAL_FORBIDDEN",
                "Action confirmation can only be granted by the authenticated human user.",
            )
        if not confirmation_id or not confirmation_id.strip():
            raise ForbiddenError(
                "CONFIRMATION_REQUIRED",
                "Explicit confirmation_id is required; silence is never treated as consent.",
            )

        with self._lock:
            stored = self._confirmations.get(confirmation_id)
            if stored is None:
                raise ForbiddenError(
                    "CONFIRMATION_NOT_FOUND",
                    "Confirmation request does not exist or has already been cleared.",
                )
            if stored.owner_uid != owner_uid:
                raise ForbiddenError(
                    "CONFIRMATION_OWNER_MISMATCH",
                    "Confirmation request belongs to a different user.",
                )
            if stored.task_id != task_id or stored.step_id != step.step_id:
                raise ForbiddenError(
                    "CONFIRMATION_ACTION_MISMATCH",
                    "Confirmation token cannot be reused across tasks or steps.",
                )
            if stored.action_fingerprint != step.action_fingerprint():
                raise ForbiddenError(
                    "CONFIRMATION_FINGERPRINT_MISMATCH",
                    "Action parameters changed after confirmation was requested; fresh confirmation required.",
                )
            if stored.consumed or stored.declined:
                raise ForbiddenError(
                    "CONFIRMATION_ALREADY_USED",
                    "Confirmation token has already been used and cannot be replayed.",
                )
            if now_ms > stored.expires_at_ms:
                raise ForbiddenError(
                    "CONFIRMATION_EXPIRED",
                    "Confirmation request expired; please request a fresh confirmation.",
                )

            updated = replace(stored, consumed=bool(approved), declined=not bool(approved))
            self._confirmations[confirmation_id] = updated
            return updated

    def get_confirmation(self, confirmation_id: str) -> ConfirmationRequest | None:
        with self._lock:
            return self._confirmations.get(confirmation_id)

    def revalidate_before_execution(
        self,
        *,
        owner_uid: str,
        task_owner_uid: str,
        task_id: str,
        step: TaskStep,
    ) -> None:
        if not owner_uid or owner_uid != task_owner_uid:
            raise ForbiddenError("TASK_OWNER_MISMATCH", "Authenticated user no longer owns this task.")
        if not step.requires_confirmation:
            return
        cid = step.confirmed_token_id
        if not cid:
            raise ForbiddenError(
                "STEP_UNCONFIRMED",
                f"Step '{step.step_id}' requires explicit user confirmation prior to execution.",
            )
        with self._lock:
            conf = self._confirmations.get(cid)
            if (
                conf is None
                or conf.owner_uid != owner_uid
                or conf.task_id != task_id
                or conf.step_id != step.step_id
                or conf.action_fingerprint != step.action_fingerprint()
                or not conf.consumed
                or conf.declined
            ):
                raise ForbiddenError(
                    "STEP_CONFIRMATION_INVALID",
                    f"Confirmation verification failed right before executing step '{step.step_id}'.",
                )
