from __future__ import annotations

from dataclasses import dataclass, field
import hashlib
import re
import threading
import time
from typing import Any

from app.core.errors import BadRequestError, ForbiddenError
from app.security.redaction import redact_text
from app.teacher_council.models import (
    TeacherBudgetConfig,
    TeacherProviderCallRequest,
    TeacherResponse,
    TeacherTaskKind,
    TeacherTaskRequest,
    now_ms,
)
from app.teacher_council.registry import TeacherRegistry

_PII_REJECT_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"\bsk-[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bgsk_[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{12,}\b"),
    re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"),
    re.compile(r"\b(?:\+?\d{1,3}[\s-]?)?(?:\(?\d{3}\)?[\s-]?)\d{3}[\s-]?\d{4}\b"),
)


@dataclass
class _OwnerBudgetUsage:
    day_utc: str
    month_utc: str
    daily_requests: int = 0
    daily_spend_usd: float = 0.0
    monthly_spend_usd: float = 0.0


class TeacherCostController:
    """Enforces strict teacher request and USD spend caps with zero silent top-ups."""

    def __init__(self, default_config: TeacherBudgetConfig | None = None) -> None:
        self._lock = threading.Lock()
        self._default_config = default_config or TeacherBudgetConfig()
        self._owner_configs: dict[str, TeacherBudgetConfig] = {}
        self._usage: dict[str, _OwnerBudgetUsage] = {}

    def get_config(self, owner_uid: str) -> TeacherBudgetConfig:
        with self._lock:
            return self._owner_configs.get(owner_uid, self._default_config)

    def update_config(
        self,
        owner_uid: str,
        *,
        daily_budget_usd: float | None = None,
        monthly_budget_usd: float | None = None,
        max_daily_requests: int | None = None,
        max_tokens_per_request: int | None = None,
        allow_private_conversation_learning: bool | None = None,
    ) -> TeacherBudgetConfig:
        with self._lock:
            cur = self._owner_configs.get(owner_uid, self._default_config)
            updated = TeacherBudgetConfig(
                daily_budget_usd=max(0.0, daily_budget_usd) if daily_budget_usd is not None else cur.daily_budget_usd,
                monthly_budget_usd=max(0.0, monthly_budget_usd) if monthly_budget_usd is not None else cur.monthly_budget_usd,
                max_daily_requests=max(0, max_daily_requests) if max_daily_requests is not None else cur.max_daily_requests,
                max_tokens_per_request=min(8192, max(64, max_tokens_per_request)) if max_tokens_per_request is not None else cur.max_tokens_per_request,
                allow_private_conversation_learning=(
                    allow_private_conversation_learning
                    if allow_private_conversation_learning is not None
                    else cur.allow_private_conversation_learning
                ),
                allow_auto_top_up=False,
            )
            self._owner_configs[owner_uid] = updated
            return updated

    def _current_usage(self, owner_uid: str) -> _OwnerBudgetUsage:
        day_str = time.strftime("%Y-%m-%d", time.gmtime())
        month_str = time.strftime("%Y-%m", time.gmtime())
        usage = self._usage.get(owner_uid)
        if usage is None:
            usage = _OwnerBudgetUsage(day_utc=day_str, month_utc=month_str)
            self._usage[owner_uid] = usage
            return usage
        if usage.month_utc != month_str:
            usage.month_utc = month_str
            usage.monthly_spend_usd = 0.0
        if usage.day_utc != day_str:
            usage.day_utc = day_str
            usage.daily_requests = 0
            usage.daily_spend_usd = 0.0
        return usage

    def reserve_request_slot(self, owner_uid: str, requested_count: int = 1) -> tuple[bool, str]:
        with self._lock:
            cfg = self._owner_configs.get(owner_uid, self._default_config)
            usage = self._current_usage(owner_uid)
            if usage.daily_requests + requested_count > cfg.max_daily_requests:
                return False, f"Daily teacher request limit ({cfg.max_daily_requests}) reached."
            if usage.daily_spend_usd >= cfg.daily_budget_usd:
                return False, f"Daily teacher USD budget (${cfg.daily_budget_usd:.2f}) exhausted; auto top-up disabled."
            if usage.monthly_spend_usd >= cfg.monthly_budget_usd:
                return False, f"Monthly teacher USD budget (${cfg.monthly_budget_usd:.2f}) exhausted; auto top-up disabled."
            return True, "ok"

    def record_spend(self, owner_uid: str, requests: int, cost_usd: float) -> None:
        with self._lock:
            usage = self._current_usage(owner_uid)
            usage.daily_requests += max(0, requests)
            usage.daily_spend_usd = round(usage.daily_spend_usd + max(0.0, cost_usd), 6)
            usage.monthly_spend_usd = round(usage.monthly_spend_usd + max(0.0, cost_usd), 6)

    def get_summary(self, owner_uid: str) -> dict[str, Any]:
        with self._lock:
            cfg = self._owner_configs.get(owner_uid, self._default_config)
            usage = self._current_usage(owner_uid)
            return {
                "daily_budget_usd": cfg.daily_budget_usd,
                "monthly_budget_usd": cfg.monthly_budget_usd,
                "max_daily_requests": cfg.max_daily_requests,
                "max_tokens_per_request": cfg.max_tokens_per_request,
                "allow_private_conversation_learning": cfg.allow_private_conversation_learning,
                "allow_auto_top_up": False,
                "daily_requests_used": usage.daily_requests,
                "daily_spend_usd": round(usage.daily_spend_usd, 6),
                "monthly_spend_usd": round(usage.monthly_spend_usd, 6),
                "budget_exhausted": (
                    usage.daily_requests >= cfg.max_daily_requests
                    or usage.daily_spend_usd >= cfg.daily_budget_usd
                    or usage.monthly_spend_usd >= cfg.monthly_budget_usd
                ),
            }

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            removed = 0
            if owner_uid in self._owner_configs:
                del self._owner_configs[owner_uid]
                removed += 1
            if owner_uid in self._usage:
                del self._usage[owner_uid]
                removed += 1
            return removed


@dataclass(frozen=True)
class CollectedTeacherBatch:
    task_id: str
    owner_uid: str
    task_kind: TeacherTaskKind
    category: str
    sanitized_prompt: str
    responses: tuple[TeacherResponse, ...]
    partial_failure: bool
    deduplicated: bool
    cancelled: bool
    budget_blocked: bool
    total_estimated_cost_usd: float
    collected_at_ms: int = field(default_factory=now_ms)

    def successful_responses(self) -> list[TeacherResponse]:
        return [r for r in self.responses if r.succeeded]

    def to_dict(self) -> dict[str, Any]:
        return {
            "task_id": self.task_id,
            "owner_uid": self.owner_uid,
            "task_kind": self.task_kind.value,
            "category": self.category,
            "sanitized_prompt": self.sanitized_prompt,
            "responses": [r.to_dict() for r in self.responses],
            "partial_failure": self.partial_failure,
            "deduplicated": self.deduplicated,
            "cancelled": self.cancelled,
            "budget_blocked": self.budget_blocked,
            "total_estimated_cost_usd": round(self.total_estimated_cost_usd, 6),
            "succeeded_count": len(self.successful_responses()),
            "total_teachers_queried": len(self.responses),
            "collected_at_ms": self.collected_at_ms,
        }


class TeacherResponseCollector:
    """Normalizes collected responses across teachers and surfaces partial failures honestly."""

    @staticmethod
    def collect(
        *,
        task: TeacherTaskRequest,
        sanitized_prompt: str,
        responses: list[TeacherResponse],
        deduplicated: bool = False,
        cancelled: bool = False,
        budget_blocked: bool = False,
    ) -> CollectedTeacherBatch:
        succeeded = sum(1 for r in responses if r.succeeded)
        partial = (0 < succeeded < len(responses)) or (succeeded == 0 and len(responses) > 0)
        total_cost = round(sum(max(0.0, r.estimated_cost_usd) for r in responses), 6)
        return CollectedTeacherBatch(
            task_id=task.task_id,
            owner_uid=task.owner_uid,
            task_kind=task.task_kind,
            category=task.category,
            sanitized_prompt=sanitized_prompt,
            responses=tuple(responses),
            partial_failure=partial,
            deduplicated=deduplicated,
            cancelled=cancelled,
            budget_blocked=budget_blocked,
            total_estimated_cost_usd=total_cost,
        )


class TeacherRequestCoordinator:
    """
    Coordinates bounded learning tasks for the Teacher Council:
    - Privacy gate (blocks private conversations/memories unless explicit opt-in & PII-free)
    - Knowledge Engine separation gate (blocks raw RAG documents)
    - Redaction + context minimization
    - Prompt deduplication
    - Cost & request cap enforcement
    - Cancellation, timeout, and partial-failure preservation
    """

    def __init__(
        self,
        *,
        teacher_registry: TeacherRegistry,
        cost_controller: TeacherCostController | None = None,
    ) -> None:
        self._registry = teacher_registry
        self._cost = cost_controller or TeacherCostController()
        self._lock = threading.Lock()
        self._cancel_events: dict[str, tuple[str, threading.Event]] = {}
        self._dedupe_cache: dict[tuple[str, str], CollectedTeacherBatch] = {}

    @property
    def cost_controller(self) -> TeacherCostController:
        return self._cost

    def sanitize_learning_prompt(self, raw_prompt: str, max_chars: int = 3500) -> tuple[str, bool]:
        raw_trimmed = (raw_prompt or "").strip()
        cleaned = redact_text(raw_trimmed, max_length=max_chars)
        for pat in _PII_REJECT_PATTERNS:
            if pat.search(raw_trimmed):
                return cleaned, False
        return cleaned, True

    def cancel_task(self, owner_uid: str, task_id: str) -> dict[str, Any]:
        with self._lock:
            entry = self._cancel_events.get(task_id)
            if entry is None:
                # Register pre-cancellation so an upcoming run with same task_id cancels immediately.
                ev = threading.Event()
                ev.set()
                self._cancel_events[task_id] = (owner_uid, ev)
                return {"task_id": task_id, "cancelled": True, "state": "PRE_CANCELLED"}
            rec_owner, ev = entry
            if rec_owner != owner_uid:
                raise PermissionError("Cannot cancel another owner's teacher council task.")
            ev.set()
            return {"task_id": task_id, "cancelled": True, "state": "CANCELLED"}

    def execute_task(
        self,
        task: TeacherTaskRequest,
        *,
        pre_cancelled: bool = False,
    ) -> CollectedTeacherBatch:
        if not task.prompt.strip():
            raise BadRequestError("INVALID_TEACHER_PROMPT", "Teacher prompt must not be empty.")
        if task.source_origin.strip().lower() in {
            "knowledge_engine_raw_doc",
            "rag_chunk",
            "knowledge_library",
            "research_unapproved",
            "memory_private_unapproved",
        }:
            raise BadRequestError(
                "KNOWLEDGE_TRAINING_ISOLATION",
                "Knowledge Engine, unapproved research, and private memory records cannot be fed into training tasks automatically.",
            )

        cfg = self._cost.get_config(task.owner_uid)
        if task.includes_private_conversation:
            if not (task.explicit_user_opt_in and cfg.allow_private_conversation_learning):
                raise ForbiddenError(
                    "PRIVATE_CONVERSATION_LEARNING_BLOCKED",
                    "Private conversations and personal memories are excluded from Teacher Council learning unless explicitly opted in.",
                )

        sanitized_prompt, pii_clean = self.sanitize_learning_prompt(task.prompt)
        if not pii_clean:
            raise BadRequestError(
                "PII_DETECTED_IN_TEACHER_PROMPT",
                "Teacher prompt contains PII or secret patterns and was blocked before transmission.",
            )

        teacher_ids = tuple(
            dict.fromkeys(tid.strip() for tid in task.teacher_ids if tid.strip())
        )
        if not teacher_ids:
            raise BadRequestError("NO_TEACHERS_SELECTED", "At least one teacher_id is required.")

        if task.task_kind == TeacherTaskKind.SINGLE_TEACHER:
            teacher_ids = teacher_ids[:1]

        prompt_digest = hashlib.sha256(
            f"{task.task_kind.value}|{task.category}|{'|'.join(sorted(teacher_ids))}|{sanitized_prompt}|{task.follow_up_instruction}|{task.target_response_to_critique}".encode(
                "utf-8"
            )
        ).hexdigest()
        cache_key = (task.owner_uid, task.dedupe_key or prompt_digest)

        with self._lock:
            existing_batch = self._dedupe_cache.get(cache_key)
            if existing_batch is not None and not pre_cancelled:
                return CollectedTeacherBatch(
                    task_id=task.task_id,
                    owner_uid=existing_batch.owner_uid,
                    task_kind=existing_batch.task_kind,
                    category=existing_batch.category,
                    sanitized_prompt=existing_batch.sanitized_prompt,
                    responses=existing_batch.responses,
                    partial_failure=existing_batch.partial_failure,
                    deduplicated=True,
                    cancelled=False,
                    budget_blocked=existing_batch.budget_blocked,
                    total_estimated_cost_usd=0.0,
                )
            existing_ev = self._cancel_events.get(task.task_id)
            if existing_ev is not None and existing_ev[0] == task.owner_uid:
                cancel_event = existing_ev[1]
            else:
                cancel_event = threading.Event()
                self._cancel_events[task.task_id] = (task.owner_uid, cancel_event)
            if pre_cancelled:
                cancel_event.set()

        if cancel_event.is_set():
            return TeacherResponseCollector.collect(
                task=task,
                sanitized_prompt=sanitized_prompt,
                responses=[
                    TeacherResponse(
                        teacher_id=tid,
                        provider_id=tid.replace("_teacher", ""),
                        model_id="cancelled",
                        task_id=task.task_id,
                        status="CANCELLED",
                        content="",
                        error_code="TEACHER_TASK_CANCELLED",
                        error_message="Task was cancelled prior to teacher dispatch.",
                    )
                    for tid in teacher_ids
                ],
                cancelled=True,
            )

        effective_prompt = self._build_minimal_teacher_prompt(task, sanitized_prompt)
        responses: list[TeacherResponse] = []

        for tid in teacher_ids:
            if cancel_event.is_set():
                responses.append(
                    TeacherResponse(
                        teacher_id=tid,
                        provider_id=tid.replace("_teacher", ""),
                        model_id="cancelled",
                        task_id=task.task_id,
                        status="CANCELLED",
                        content="",
                        error_code="TEACHER_TASK_CANCELLED",
                        error_message="Task was cancelled mid-execution.",
                    )
                )
                continue

            adapter = self._registry.get(tid)
            if adapter is None:
                responses.append(
                    TeacherResponse(
                        teacher_id=tid,
                        provider_id=tid.replace("_teacher", ""),
                        model_id="unregistered",
                        task_id=task.task_id,
                        status="NOT_CONFIGURED",
                        content="",
                        error_code="UNKNOWN_TEACHER",
                        error_message=f"Teacher '{tid}' is not registered.",
                    )
                )
                continue

            ready, reason = adapter.is_configured()
            if not ready:
                responses.append(
                    TeacherResponse(
                        teacher_id=tid,
                        provider_id=adapter.provider_id,
                        model_id=adapter.capability_spec.default_model_id,
                        task_id=task.task_id,
                        status="NOT_CONFIGURED",
                        content="",
                        error_code="PROVIDER_NOT_CONFIGURED",
                        error_message=reason,
                    )
                )
                continue

            allowed, budget_msg = self._cost.reserve_request_slot(task.owner_uid, 1)
            if not allowed:
                responses.append(
                    TeacherResponse(
                        teacher_id=tid,
                        provider_id=adapter.provider_id,
                        model_id=adapter.capability_spec.default_model_id,
                        task_id=task.task_id,
                        status="FAILED",
                        content="",
                        error_code="TEACHER_BUDGET_EXHAUSTED",
                        error_message=budget_msg,
                    )
                )
                return TeacherResponseCollector.collect(
                    task=task,
                    sanitized_prompt=sanitized_prompt,
                    responses=responses,
                    budget_blocked=True,
                )

            call_req = TeacherProviderCallRequest(
                task_id=task.task_id,
                owner_uid=task.owner_uid,
                prompt=effective_prompt,
                system_instruction=task.system_instruction or self._default_system_instruction(task),
                max_output_tokens=min(task.max_output_tokens, cfg.max_tokens_per_request),
            )
            resp = adapter.ask(call_req, cancel_event=cancel_event)
            self._registry.record_outcome(
                teacher_id=tid,
                success=resp.succeeded,
                latency_ms=resp.latency_ms,
                total_tokens=resp.total_tokens,
                estimated_cost_usd=resp.estimated_cost_usd,
                error_code=resp.error_code,
            )
            if resp.status not in {"NOT_CONFIGURED", "CANCELLED"}:
                self._cost.record_spend(task.owner_uid, requests=1, cost_usd=resp.estimated_cost_usd)
            responses.append(resp)

        batch = TeacherResponseCollector.collect(
            task=task,
            sanitized_prompt=sanitized_prompt,
            responses=responses,
            cancelled=cancel_event.is_set(),
        )
        if batch.successful_responses() and not batch.cancelled:
            with self._lock:
                self._dedupe_cache[cache_key] = batch
        return batch

    @staticmethod
    def _build_minimal_teacher_prompt(task: TeacherTaskRequest, sanitized_prompt: str) -> str:
        if task.task_kind == TeacherTaskKind.CRITIQUE and task.target_response_to_critique.strip():
            return (
                f"Evaluate and critique the candidate answer objectively.\n"
                f"Prompt: {sanitized_prompt}\n"
                f"Candidate Answer: {redact_text(task.target_response_to_critique, max_length=2000)}"
            )
        if task.task_kind == TeacherTaskKind.CLARIFICATION and task.follow_up_instruction.strip():
            return (
                f"Original Prompt: {sanitized_prompt}\n"
                f"Clarification Focus: {redact_text(task.follow_up_instruction, max_length=600)}"
            )
        if task.reference_context.strip():
            return f"{sanitized_prompt}\n\nBounded Reference Context:\n{redact_text(task.reference_context, max_length=1200)}"
        return sanitized_prompt

    @staticmethod
    def _default_system_instruction(task: TeacherTaskRequest) -> str:
        return (
            f"Provide a concise, accurate, safe response for Yuzin training category '{task.category}' "
            f"in language '{task.language}'. Explicitly state uncertainty when facts cannot be verified."
        )

    def clear_owner_state(self, owner_uid: str) -> int:
        cleared = self._cost.clear_owner_state(owner_uid)
        with self._lock:
            cache_keys = [k for k in self._dedupe_cache if k[0] == owner_uid]
            for k in cache_keys:
                del self._dedupe_cache[k]
                cleared += 1
            ev_keys = [tid for tid, (owner, _) in self._cancel_events.items() if owner == owner_uid]
            for tid in ev_keys:
                del self._cancel_events[tid]
                cleared += 1
        return cleared
