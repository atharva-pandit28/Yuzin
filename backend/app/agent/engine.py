from __future__ import annotations

from dataclasses import replace
import threading
import time
from typing import Any, Callable
import uuid

from app.agent.classifier import AgentIntentClassifier
from app.agent.executor import AgentTaskExecutor, ToolHandler
from app.agent.models import (
    AgentIntentType,
    AuditEvent,
    ExecutionState,
    IntentClassificationResult,
    TaskPlan,
)
from app.agent.planner import BoundedTaskPlanner
from app.agent.registry import AgentToolRegistry
from app.agent.safety import ActionSafetyEngine
from app.conversation_intel.engine import ConversationIntelligenceEngine
from app.core.errors import BadRequestError, ForbiddenError, NotFoundError
from app.knowledge.engine import KnowledgeEngine
from app.memory.engine import MemoryEngine
from app.schemas.contracts import ContextTurn


class AgentOrchestrationEngine:
    """
    Facade unifying intent classification, bounded planning, tool validation,
    risk-based confirmation safety, task execution lifecycle, and owner isolation.
    """

    def __init__(
        self,
        *,
        knowledge_engine: KnowledgeEngine | None = None,
        memory_engine: MemoryEngine | None = None,
        conversation_intel_engine: ConversationIntelligenceEngine | None = None,
        research_engine: Any = None,
        now_ms_fn: Callable[[], int] | None = None,
    ) -> None:
        self._now_ms_fn = now_ms_fn or (lambda: int(time.time() * 1000))
        self.classifier = AgentIntentClassifier()
        self.registry = AgentToolRegistry()
        self.safety = ActionSafetyEngine()
        self.planner = BoundedTaskPlanner(self.registry, self.safety)
        self.executor = AgentTaskExecutor(
            registry=self.registry,
            safety=self.safety,
            knowledge_engine=knowledge_engine,
            memory_engine=memory_engine,
            conversation_intel_engine=conversation_intel_engine,
            research_engine=research_engine,
            now_ms_fn=self._now_ms_fn,
        )
        self._lock = threading.RLock()
        self._tasks: dict[str, TaskPlan] = {}
        self._audit_events: list[AuditEvent] = []
        self._cancelled_task_ids: set[str] = set()
        self._idempotency: dict[tuple[str, str], str] = {}

    def shutdown(self, wait: bool = False) -> None:
        self.executor.shutdown(wait=wait)

    def register_tool_handler(self, tool_id: str, handler: ToolHandler) -> None:
        self.executor.register_handler(tool_id, handler)

    def classify(
        self,
        *,
        user_message: str,
        has_recent_context: bool = False,
        last_assistant_asked_confirmation: bool = False,
    ) -> IntentClassificationResult:
        return self.classifier.classify(
            user_message,
            has_recent_context=has_recent_context,
            last_assistant_asked_confirmation=last_assistant_asked_confirmation,
        )

    def plan_only(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        user_message: str,
        proposed_steps: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        classification = self.classify(user_message=user_message)
        if classification.intent in {
            AgentIntentType.GENERAL_CONVERSATION,
            AgentIntentType.INFORMATION_REQUEST,
            AgentIntentType.CLARIFICATION_REQUIRED,
            AgentIntentType.UNSUPPORTED_REQUEST,
        } and proposed_steps is None:
            return {
                "classification": classification.to_dict(),
                "plan": None,
                "note": classification.clarification_prompt or classification.rationale,
            }
        plan = self.planner.build_plan(
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            user_message=user_message,
            classification=classification,
            proposed_steps=proposed_steps,
            now_ms=self._now_ms_fn(),
        )
        return {
            "classification": classification.to_dict(),
            "plan": plan.to_dict(),
        }

    def submit_task(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        user_message: str,
        proposed_steps: list[dict[str, Any]] | None = None,
        idempotency_key: str | None = None,
        session_turns: tuple[ContextTurn, ...] = (),
        auto_execute: bool = True,
    ) -> dict[str, Any]:
        clean_idem = (idempotency_key or "").strip()
        if clean_idem:
            with self._lock:
                existing_id = self._idempotency.get((owner_uid, clean_idem))
                if existing_id and existing_id in self._tasks:
                    existing = self._tasks[existing_id]
                    return {
                        "replayed": True,
                        "classification": self.classify(user_message=user_message).to_dict(),
                        "task": existing.to_dict(),
                    }

        classification = self.classify(
            user_message=user_message,
            has_recent_context=bool(session_turns),
        )

        # Conversation, clarification, and unsupported requests do NOT construct unsafe plans
        if proposed_steps is None and classification.intent in {
            AgentIntentType.GENERAL_CONVERSATION,
            AgentIntentType.INFORMATION_REQUEST,
            AgentIntentType.CLARIFICATION_REQUIRED,
            AgentIntentType.UNSUPPORTED_REQUEST,
        }:
            return {
                "replayed": False,
                "classification": classification.to_dict(),
                "task": None,
                "message": classification.clarification_prompt or classification.rationale,
            }

        now_ms = self._now_ms_fn()
        plan = self.planner.build_plan(
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            user_message=user_message,
            classification=classification,
            proposed_steps=proposed_steps,
            now_ms=now_ms,
        )

        with self._lock:
            self._tasks[plan.task_id] = plan
            if clean_idem:
                self._idempotency[(owner_uid, clean_idem)] = plan.task_id
            self._audit_events.append(
                AuditEvent(
                    event_id=f"aud_{uuid.uuid4().hex[:12]}",
                    owner_uid=owner_uid,
                    task_id=plan.task_id,
                    step_id=None,
                    event_type="TASK_PLANNED",
                    from_state=ExecutionState.CLASSIFYING.value,
                    to_state=plan.state.value,
                    detail=f"Planned {len(plan.steps)} step(s) for intent {classification.intent.value}.",
                    timestamp_ms=now_ms,
                )
            )

        if auto_execute:
            events_sink: list[AuditEvent] = []
            executed = self.executor.execute(
                plan,
                authenticated_uid=owner_uid,
                session_turns=session_turns,
                cancelled_flag=lambda: plan.task_id in self._cancelled_task_ids,
                audit_sink=events_sink,
            )
            with self._lock:
                self._tasks[executed.task_id] = executed
                self._audit_events.extend(events_sink)
            plan = executed

        return {
            "replayed": False,
            "classification": classification.to_dict(),
            "task": plan.to_dict(),
        }

    def confirm_task(
        self,
        *,
        owner_uid: str,
        task_id: str,
        confirmation_id: str,
        approved: bool,
        approver_role: str = "user",
        proposed_by_model: bool = False,
        session_turns: tuple[ContextTurn, ...] = (),
    ) -> dict[str, Any]:
        plan = self._get_owned_plan(owner_uid, task_id)
        if plan.state != ExecutionState.AWAITING_CONFIRMATION or plan.pending_confirmation is None:
            raise BadRequestError(
                "NO_PENDING_CONFIRMATION",
                "Task is not currently awaiting confirmation.",
            )

        step_id = plan.pending_confirmation.step_id
        target_step = next((s for s in plan.steps if s.step_id == step_id), None)
        if target_step is None:
            raise NotFoundError("STEP_NOT_FOUND", "Pending step no longer exists on task.")

        conf = self.safety.consume_confirmation(
            owner_uid=owner_uid,
            task_id=task_id,
            step=target_step,
            confirmation_id=confirmation_id,
            approved=approved,
            approver_role=approver_role,
            proposed_by_model=proposed_by_model,
            now_ms=self._now_ms_fn(),
        )

        now_ms = self._now_ms_fn()
        if not approved:
            cancelled_steps = tuple(
                replace(s, state=ExecutionState.CANCELLED, error_message="User declined confirmation.")
                if s.state not in {ExecutionState.COMPLETED, ExecutionState.FAILED}
                else s
                for s in plan.steps
            )
            declined_plan = replace(
                plan.transition(ExecutionState.CANCELLED, now_ms, "Action declined by user; no changes applied."),
                steps=cancelled_steps,
                pending_confirmation=None,
            )
            with self._lock:
                self._tasks[task_id] = declined_plan
                self._audit_events.append(
                    AuditEvent(
                        event_id=f"aud_{uuid.uuid4().hex[:12]}",
                        owner_uid=owner_uid,
                        task_id=task_id,
                        step_id=step_id,
                        event_type="CONFIRMATION_DECLINED",
                        from_state=ExecutionState.AWAITING_CONFIRMATION.value,
                        to_state=ExecutionState.CANCELLED.value,
                        detail=f"User declined confirmation for step '{target_step.title}'.",
                        timestamp_ms=now_ms,
                    )
                )
            return declined_plan.to_dict()

        confirmed_steps = tuple(
            replace(s, state=ExecutionState.READY, confirmed_token_id=conf.confirmation_id)
            if s.step_id == step_id
            else s
            for s in plan.steps
        )
        resumed = replace(plan, steps=confirmed_steps, pending_confirmation=None)
        with self._lock:
            self._audit_events.append(
                AuditEvent(
                    event_id=f"aud_{uuid.uuid4().hex[:12]}",
                    owner_uid=owner_uid,
                    task_id=task_id,
                    step_id=step_id,
                    event_type="CONFIRMATION_GRANTED",
                    from_state=ExecutionState.AWAITING_CONFIRMATION.value,
                    to_state=ExecutionState.READY.value,
                    detail=f"User confirmed step '{target_step.title}'.",
                    timestamp_ms=now_ms,
                )
            )
        events_sink: list[AuditEvent] = []
        executed = self.executor.execute(
            resumed,
            authenticated_uid=owner_uid,
            session_turns=session_turns,
            cancelled_flag=lambda: task_id in self._cancelled_task_ids,
            audit_sink=events_sink,
        )
        with self._lock:
            self._tasks[task_id] = executed
            self._audit_events.extend(events_sink)
        return executed.to_dict()

    def cancel_task(self, *, owner_uid: str, task_id: str) -> dict[str, Any]:
        plan = self._get_owned_plan(owner_uid, task_id)
        if plan.state == ExecutionState.COMPLETED:
            raise BadRequestError("TASK_ALREADY_COMPLETED", "Completed tasks cannot be cancelled.")
        now_ms = self._now_ms_fn()
        with self._lock:
            self._cancelled_task_ids.add(task_id)
        if plan.state == ExecutionState.CANCELLED:
            return plan.to_dict()

        cancelled_steps = tuple(
            replace(s, state=ExecutionState.CANCELLED, error_message="Cancelled by user.")
            if s.state not in {ExecutionState.COMPLETED, ExecutionState.FAILED, ExecutionState.TIMED_OUT}
            else s
            for s in plan.steps
        )
        prev_st = plan.state.value
        cancelled_plan = replace(
            plan.transition(ExecutionState.CANCELLED, now_ms, "Task cancelled by user."),
            steps=cancelled_steps,
            pending_confirmation=None,
        )
        with self._lock:
            self._tasks[task_id] = cancelled_plan
            self._audit_events.append(
                AuditEvent(
                    event_id=f"aud_{uuid.uuid4().hex[:12]}",
                    owner_uid=owner_uid,
                    task_id=task_id,
                    step_id=None,
                    event_type="TASK_CANCELLED",
                    from_state=prev_st,
                    to_state=ExecutionState.CANCELLED.value,
                    detail="Task cancelled at user request.",
                    timestamp_ms=now_ms,
                )
            )
        return cancelled_plan.to_dict()

    def retry_task(
        self,
        *,
        owner_uid: str,
        task_id: str,
        session_turns: tuple[ContextTurn, ...] = (),
    ) -> dict[str, Any]:
        plan = self._get_owned_plan(owner_uid, task_id)
        if plan.state not in {ExecutionState.FAILED, ExecutionState.PARTIALLY_COMPLETED, ExecutionState.TIMED_OUT}:
            raise BadRequestError(
                "TASK_NOT_RETRYABLE",
                f"Task in state '{plan.state.value}' cannot be retried.",
            )
        retryable_steps = []
        changed = False
        for s in plan.steps:
            if s.state in {ExecutionState.FAILED, ExecutionState.TIMED_OUT} and s.recoverable:
                retryable_steps.append(
                    replace(
                        s,
                        state=ExecutionState.READY,
                        error_code="",
                        error_message="",
                        confirmed_token_id=None if s.requires_confirmation else s.confirmed_token_id,
                    )
                )
                changed = True
            else:
                retryable_steps.append(s)

        if not changed:
            raise BadRequestError(
                "NO_RECOVERABLE_STEPS",
                "Failed steps are non-recoverable and must not be blindly retried.",
            )

        requeued = replace(plan, steps=tuple(retryable_steps))
        events_sink: list[AuditEvent] = []
        executed = self.executor.execute(
            requeued,
            authenticated_uid=owner_uid,
            session_turns=session_turns,
            cancelled_flag=lambda: task_id in self._cancelled_task_ids,
            audit_sink=events_sink,
        )
        with self._lock:
            self._tasks[task_id] = executed
            self._audit_events.extend(events_sink)
        return executed.to_dict()

    def get_task(self, owner_uid: str, task_id: str) -> dict[str, Any]:
        return self._get_owned_plan(owner_uid, task_id).to_dict()

    def list_tasks(self, owner_uid: str, limit: int = 25) -> list[dict[str, Any]]:
        with self._lock:
            owned = [t for t in self._tasks.values() if t.owner_uid == owner_uid]
            owned.sort(key=lambda t: t.updated_at_ms, reverse=True)
            return [t.to_dict() for t in owned[:limit]]

    def list_tools(self) -> list[dict[str, Any]]:
        return [t.to_dict() for t in self.registry.list_tools()]

    def get_diagnostics(self, owner_uid: str) -> dict[str, Any]:
        with self._lock:
            owned_tasks = [t for t in self._tasks.values() if t.owner_uid == owner_uid]
            owned_audits = [a for a in self._audit_events if a.owner_uid == owner_uid]
            tools = self.registry.list_tools()
            available_tools = [t for t in tools if t.available]
            pending_confirmations = [
                t.pending_confirmation.to_dict()
                for t in owned_tasks
                if t.state == ExecutionState.AWAITING_CONFIRMATION and t.pending_confirmation is not None
            ]
            failed_tasks = [
                t.task_id
                for t in owned_tasks
                if t.state in {ExecutionState.FAILED, ExecutionState.TIMED_OUT, ExecutionState.PARTIALLY_COMPLETED}
            ]
            return {
                "contract_version": "v1",
                "intent_classifier_status": "active",
                "planner_status": "active",
                "safety_policy_status": "strict_human_gated",
                "medium_auto_approve_enabled": self.safety.get_owner_medium_policy(owner_uid),
                "registered_tools_count": len(tools),
                "available_server_tools_count": len(available_tools),
                "device_delegated_tools_count": len(tools) - len(available_tools),
                "total_tasks": len(owned_tasks),
                "pending_confirmations_count": len(pending_confirmations),
                "pending_confirmations": pending_confirmations,
                "failed_or_partial_task_ids": failed_tasks,
                "recent_audit_events": [e.to_dict() for e in owned_audits[-12:]],
            }

    def clear_owner_state(self, owner_uid: str) -> int:
        with self._lock:
            task_ids = [tid for tid, t in self._tasks.items() if t.owner_uid == owner_uid]
            for tid in task_ids:
                del self._tasks[tid]
                self._cancelled_task_ids.discard(tid)
            self._audit_events = [a for a in self._audit_events if a.owner_uid != owner_uid]
            idem_keys = [k for k in self._idempotency if k[0] == owner_uid]
            for k in idem_keys:
                del self._idempotency[k]
            conf_cleared = self.safety.clear_owner_state(owner_uid)
            return len(task_ids) + conf_cleared

    def _get_owned_plan(self, owner_uid: str, task_id: str) -> TaskPlan:
        with self._lock:
            plan = self._tasks.get(task_id)
        if plan is None:
            raise NotFoundError("TASK_NOT_FOUND", f"Task '{task_id}' was not found.")
        if plan.owner_uid != owner_uid:
            raise ForbiddenError("TASK_FORBIDDEN", "You do not have permission to access this task.")
        return plan
