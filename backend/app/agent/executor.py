from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor, TimeoutError as FutureTimeoutError
from dataclasses import replace
import time
from typing import Any, Callable
import uuid

from app.agent.models import (
    ActionRiskLevel,
    AuditEvent,
    ExecutionState,
    TERMINAL_STATES,
    TaskPlan,
    TaskStep,
)
from app.agent.registry import AgentToolRegistry
from app.agent.safety import ActionSafetyEngine
from app.conversation_intel.engine import ConversationIntelligenceEngine
from app.knowledge.engine import KnowledgeEngine
from app.memory.engine import MemoryEngine
from app.schemas.contracts import ContextTurn


ToolHandler = Callable[[str, dict[str, Any], TaskStep], dict[str, Any]]


class AgentTaskExecutor:
    """
    Dependency-aware bounded execution engine managing all 12 ExecutionState values,
    safe parallel LOW-risk read steps, timeouts, cancellations, limited retries,
    confirmation pauses, and redacted audit events.
    """

    def __init__(
        self,
        *,
        registry: AgentToolRegistry,
        safety: ActionSafetyEngine,
        knowledge_engine: KnowledgeEngine | None = None,
        memory_engine: MemoryEngine | None = None,
        conversation_intel_engine: ConversationIntelligenceEngine | None = None,
        research_engine: Any = None,
        custom_handlers: dict[str, ToolHandler] | None = None,
        now_ms_fn: Callable[[], int] | None = None,
    ) -> None:
        self._registry = registry
        self._safety = safety
        self._knowledge_engine = knowledge_engine
        self._memory_engine = memory_engine
        self._conversation_intel_engine = conversation_intel_engine
        self._research_engine = research_engine
        self._custom_handlers: dict[str, ToolHandler] = dict(custom_handlers or {})
        self._now_ms_fn = now_ms_fn or (lambda: int(time.time() * 1000))
        self._pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="yuzin-agent")

    def shutdown(self, wait: bool = False) -> None:
        self._pool.shutdown(wait=wait)

    def register_handler(self, tool_id: str, handler: ToolHandler) -> None:
        self._custom_handlers[tool_id] = handler

    def execute(
        self,
        plan: TaskPlan,
        *,
        authenticated_uid: str,
        session_turns: tuple[ContextTurn, ...] = (),
        cancelled_flag: Callable[[], bool] | None = None,
        audit_sink: list[AuditEvent] | None = None,
    ) -> TaskPlan:
        events = audit_sink if audit_sink is not None else []
        current = plan
        started_at_ms = self._now_ms_fn()

        def emit(step_id: str | None, event_type: str, from_st: str | None, to_st: str | None, detail: str) -> None:
            events.append(
                AuditEvent(
                    event_id=f"aud_{uuid.uuid4().hex[:12]}",
                    owner_uid=authenticated_uid,
                    task_id=current.task_id,
                    step_id=step_id,
                    event_type=event_type,
                    from_state=from_st,
                    to_state=to_st,
                    detail=detail,
                    timestamp_ms=self._now_ms_fn(),
                )
            )

        if current.state == ExecutionState.CANCELLED:
            return current

        if current.state in {ExecutionState.PLANNING, ExecutionState.AWAITING_CONFIRMATION, ExecutionState.PAUSED}:
            # Check if next runnable step requires confirmation before entering RUNNING
            ready_now = self._find_ready_steps(current.steps)
            unconfirmed = [s for s in ready_now if s.requires_confirmation and not s.confirmed_token_id]
            if unconfirmed:
                target_step = unconfirmed[0]
                conf = self._safety.create_confirmation_request(
                    owner_uid=authenticated_uid,
                    task_id=current.task_id,
                    step=target_step,
                    now_ms=self._now_ms_fn(),
                )
                prev_st = current.state.value
                updated_steps = self._replace_step(
                    current.steps,
                    replace(target_step, state=ExecutionState.AWAITING_CONFIRMATION),
                )
                current = replace(
                    current.transition(
                        ExecutionState.AWAITING_CONFIRMATION,
                        self._now_ms_fn(),
                        f"Waiting for user confirmation before running '{target_step.title}'.",
                    ),
                    steps=updated_steps,
                    pending_confirmation=conf,
                )
                emit(target_step.step_id, "CONFIRMATION_REQUESTED", prev_st, current.state.value, target_step.title)
                return current

            prev_st = current.state.value
            current = replace(current.transition(ExecutionState.READY, self._now_ms_fn()), pending_confirmation=None)
            emit(None, "TASK_READY", prev_st, current.state.value, "Plan validated and ready.")

        if current.state == ExecutionState.READY or current.state in {
            ExecutionState.PARTIALLY_COMPLETED,
            ExecutionState.FAILED,
            ExecutionState.TIMED_OUT,
        }:
            prev_st = current.state.value
            current = replace(current.transition(ExecutionState.RUNNING, self._now_ms_fn()), pending_confirmation=None)
            emit(None, "TASK_STARTED", prev_st, current.state.value, "Execution started.")

        while current.state == ExecutionState.RUNNING:
            if cancelled_flag is not None and cancelled_flag():
                current = self._cancel_remaining_steps(current, emit)
                return current

            elapsed_sec = (self._now_ms_fn() - started_at_ms) / 1000.0
            if elapsed_sec > current.max_duration_seconds:
                current = self._timeout_remaining_steps(current, emit)
                return current

            ready_steps = self._find_ready_steps(current.steps)
            if not ready_steps:
                # Either all steps are done or blocked by failed dependency
                return self._finalize_plan(current, emit)

            # Check if any ready step needs confirmation right now
            needs_conf = [s for s in ready_steps if s.requires_confirmation and not s.confirmed_token_id]
            if needs_conf:
                target_step = needs_conf[0]
                conf = self._safety.create_confirmation_request(
                    owner_uid=authenticated_uid,
                    task_id=current.task_id,
                    step=target_step,
                    now_ms=self._now_ms_fn(),
                )
                updated_steps = self._replace_step(
                    current.steps,
                    replace(target_step, state=ExecutionState.AWAITING_CONFIRMATION),
                )
                prev_st = current.state.value
                current = replace(
                    current.transition(
                        ExecutionState.AWAITING_CONFIRMATION,
                        self._now_ms_fn(),
                        f"Completed earlier step(s). Waiting for user confirmation on '{target_step.title}'.",
                    ),
                    steps=updated_steps,
                    pending_confirmation=conf,
                )
                emit(target_step.step_id, "CONFIRMATION_REQUESTED", prev_st, current.state.value, target_step.title)
                return current

            # Safe parallel execution ONLY for independent LOW-risk read steps
            parallel_batch = [s for s in ready_steps if s.risk_level == ActionRiskLevel.LOW]
            if len(parallel_batch) > 1:
                futures = []
                for step in parallel_batch:
                    updated_steps = self._replace_step(current.steps, replace(step, state=ExecutionState.RUNNING))
                    current = replace(current, steps=updated_steps)
                    fut = self._pool.submit(self._run_single_step, current.owner_uid, authenticated_uid, current.task_id, step, session_turns)
                    futures.append((step, fut))

                for step, fut in futures:
                    done_step = self._collect_step_future(step, fut, emit)
                    current = replace(current, steps=self._replace_step(current.steps, done_step))
                    if done_step.state == ExecutionState.TIMED_OUT:
                        return self._timeout_remaining_steps(current, emit, already_timed_out_step=done_step.step_id)
            else:
                step = ready_steps[0]
                current = replace(current, steps=self._replace_step(current.steps, replace(step, state=ExecutionState.RUNNING)))
                fut = self._pool.submit(self._run_single_step, current.owner_uid, authenticated_uid, current.task_id, step, session_turns)
                done_step = self._collect_step_future(step, fut, emit)
                current = replace(current, steps=self._replace_step(current.steps, done_step))
                if done_step.state == ExecutionState.TIMED_OUT:
                    return self._timeout_remaining_steps(current, emit, already_timed_out_step=done_step.step_id)

        return current

    def _collect_step_future(
        self,
        step: TaskStep,
        fut: Any,
        emit: Callable[[str | None, str, str | None, str | None, str], None],
    ) -> TaskStep:
        try:
            outcome_step = fut.result(timeout=step.timeout_seconds)
            emit(
                outcome_step.step_id,
                f"STEP_{outcome_step.state.value}",
                ExecutionState.RUNNING.value,
                outcome_step.state.value,
                outcome_step.result_summary or outcome_step.error_message,
            )
            return outcome_step
        except FutureTimeoutError:
            fut.cancel()
            emit(
                step.step_id,
                "STEP_TIMED_OUT",
                ExecutionState.RUNNING.value,
                ExecutionState.TIMED_OUT.value,
                f"Step exceeded {step.timeout_seconds:.1f}s timeout.",
            )
            return replace(
                step,
                state=ExecutionState.TIMED_OUT,
                error_code="STEP_TIMEOUT",
                error_message=f"Step '{step.title}' timed out after {step.timeout_seconds:.1f}s.",
                recoverable=True,
            )

    def _run_single_step(
        self,
        task_owner_uid: str,
        authenticated_uid: str,
        task_id: str,
        step: TaskStep,
        session_turns: tuple[ContextTurn, ...],
    ) -> TaskStep:
        # Immediate pre-execution ownership and confirmation revalidation
        try:
            self._safety.revalidate_before_execution(
                owner_uid=authenticated_uid,
                task_owner_uid=task_owner_uid,
                task_id=task_id,
                step=step,
            )
        except Exception as exc:
            return replace(
                step,
                state=ExecutionState.FAILED,
                error_code="AUTHORIZATION_REJECTED",
                error_message=str(exc),
                recoverable=False,
            )

        tool = self._registry.get(step.tool_id)
        if tool is None:
            return replace(
                step,
                state=ExecutionState.FAILED,
                error_code="UNKNOWN_TOOL",
                error_message=f"Tool '{step.tool_id}' is not registered.",
                recoverable=False,
            )

        custom = self._custom_handlers.get(step.tool_id)
        if custom is None and not tool.available:
            return replace(
                step,
                state=ExecutionState.FAILED,
                error_code="TOOL_UNAVAILABLE",
                error_message=tool.unavailable_reason or f"Tool '{tool.tool_id}' is unavailable on this runtime.",
                recoverable=False,
            )

        attempts = step.retry_count
        last_err = ""
        while attempts <= step.max_retries:
            try:
                if custom is not None:
                    data = custom(authenticated_uid, step.arguments, step)
                else:
                    data = self._invoke_builtin_tool(authenticated_uid, step, session_turns)
                summary = str(data.get("summary") or f"Completed {step.title}")
                return replace(
                    step,
                    state=ExecutionState.COMPLETED,
                    retry_count=attempts,
                    result_summary=summary,
                    result_data=data,
                    error_code="",
                    error_message="",
                )
            except TimeoutError as exc:
                return replace(
                    step,
                    state=ExecutionState.TIMED_OUT,
                    retry_count=attempts,
                    error_code="STEP_TIMEOUT",
                    error_message=str(exc) or "Tool execution timed out.",
                    recoverable=True,
                )
            except Exception as exc:
                last_err = str(exc) or "Tool execution error"
                # Never blindly retry consequential mutations
                if step.risk_level != ActionRiskLevel.LOW or attempts >= step.max_retries:
                    return replace(
                        step,
                        state=ExecutionState.FAILED,
                        retry_count=attempts,
                        error_code="TOOL_EXECUTION_FAILED",
                        error_message=last_err,
                        recoverable=(step.risk_level == ActionRiskLevel.LOW),
                    )
                attempts += 1

        return replace(
            step,
            state=ExecutionState.FAILED,
            retry_count=attempts,
            error_code="RETRY_LIMIT_EXCEEDED",
            error_message=last_err or "Maximum bounded retries reached.",
            recoverable=False,
        )

    def _invoke_builtin_tool(
        self,
        owner_uid: str,
        step: TaskStep,
        session_turns: tuple[ContextTurn, ...],
    ) -> dict[str, Any]:
        args = step.arguments
        if step.tool_id == "knowledge.search":
            if self._knowledge_engine is None:
                raise RuntimeError("KnowledgeEngine is not attached.")
            res = self._knowledge_engine.search(
                owner_uid=owner_uid,
                query=str(args["query"]),
                collection_id=args.get("collection_id"),
                top_k=int(args.get("top_k") or 5),
            )
            citations = [
                {"doc_title": p.citation.doc_title, "section_title": p.citation.section_title}
                for p in res.passages
            ]
            return {
                "summary": f"Found {len(res.passages)} knowledge passage(s) for '{args['query']}'.",
                "count": len(res.passages),
                "citations": citations,
                "passages": [p.chunk.content[:220] for p in res.passages],
            }

        if step.tool_id == "knowledge.grounded_query":
            if self._knowledge_engine is None:
                raise RuntimeError("KnowledgeEngine is not attached.")
            res = self._knowledge_engine.grounded_query(
                owner_uid=owner_uid,
                query=str(args["query"]),
                top_k=int(args.get("top_k") or 5),
            )
            return {
                "summary": res.answer_guidance,
                "grounded": res.grounded,
                "citations": [c.to_dict() for c in res.citations],
            }

        if step.tool_id == "memory.search":
            if self._memory_engine is None:
                raise RuntimeError("MemoryEngine is not attached.")
            res, _bundle = self._memory_engine.retrieve_memories(
                owner_uid=owner_uid,
                query=str(args["query"]),
                top_k=int(args.get("top_k") or 5),
            )
            return {
                "summary": f"Retrieved {len(res.hits)} approved memory item(s).",
                "count": len(res.hits),
                "memories": [h.memory.content for h in res.hits],
            }

        if step.tool_id == "conversation.analyze":
            if self._conversation_intel_engine is None:
                raise RuntimeError("ConversationIntelligenceEngine is not attached.")
            analysis = self._conversation_intel_engine.analyze_only(
                owner_uid=owner_uid,
                conversation_id="agent_tool",
                user_message=str(args["message"]),
                history=session_turns,
            )
            return {
                "summary": f"Emotion cue: {analysis.emotion.primary_emotion.value}, tone: {analysis.adaptation.recommended_tone.value}.",
                "emotion": analysis.emotion.primary_emotion.value,
                "tone_recommendation": analysis.adaptation.recommended_tone.value,
                "effective_language": analysis.multilingual.effective_language,
            }

        if step.tool_id == "conversation.summarize":
            turns = list(args.get("turns") or [f"{t.role}: {t.content}" for t in session_turns])
            if not turns:
                return {"summary": "No conversation turns provided to summarize.", "turn_count": 0}
            excerpt = " | ".join(t[:90] for t in turns[-4:])
            return {"summary": f"Summarized {len(turns)} turn(s): {excerpt}", "turn_count": len(turns)}

        if step.tool_id == "research.investigate":
            if self._research_engine is None:
                raise RuntimeError("ResearchIntelligenceEngine is not attached.")
            res = self._research_engine.investigate(
                owner_uid=owner_uid,
                query=str(args["query"]),
                history=session_turns,
                force_research=bool(args.get("force_research", True)),
            )
            return {
                "summary": f"Research status: {res.overall_evidence_status.value} ({len(res.sources)} source(s)).",
                "answer_markdown": res.answer_markdown,
                "overall_evidence_status": res.overall_evidence_status.value,
                "sources": [s.to_dict() for s in res.sources],
                "claims": [c.to_dict() for c in res.claims],
            }

        raise RuntimeError(f"Tool '{step.tool_id}' has no server handler.")

    @staticmethod
    def _find_ready_steps(steps: tuple[TaskStep, ...]) -> list[TaskStep]:
        by_id = {s.step_id: s for s in steps}
        ready: list[TaskStep] = []
        for s in steps:
            if s.state not in {ExecutionState.CREATED, ExecutionState.READY, ExecutionState.AWAITING_CONFIRMATION}:
                continue
            deps = [by_id[d] for d in s.depends_on]
            if all(d.state == ExecutionState.COMPLETED for d in deps):
                ready.append(s)
        return ready

    @staticmethod
    def _replace_step(steps: tuple[TaskStep, ...], updated: TaskStep) -> tuple[TaskStep, ...]:
        return tuple(updated if s.step_id == updated.step_id else s for s in steps)

    def _cancel_remaining_steps(
        self,
        plan: TaskPlan,
        emit: Callable[[str | None, str, str | None, str | None, str], None],
    ) -> TaskPlan:
        updated = []
        for s in plan.steps:
            if s.state in TERMINAL_STATES:
                updated.append(s)
            else:
                updated.append(replace(s, state=ExecutionState.CANCELLED, error_message="Cancelled by user."))
        prev = plan.state.value
        next_plan = replace(
            plan.transition(ExecutionState.CANCELLED, self._now_ms_fn(), "Task cancelled by user."),
            steps=tuple(updated),
            pending_confirmation=None,
        )
        emit(None, "TASK_CANCELLED", prev, next_plan.state.value, "Task cancelled cleanly.")
        return next_plan

    def _timeout_remaining_steps(
        self,
        plan: TaskPlan,
        emit: Callable[[str | None, str, str | None, str | None, str], None],
        already_timed_out_step: str | None = None,
    ) -> TaskPlan:
        updated = []
        for s in plan.steps:
            if s.state in TERMINAL_STATES or s.step_id == already_timed_out_step:
                updated.append(s)
            else:
                updated.append(
                    replace(
                        s,
                        state=ExecutionState.TIMED_OUT,
                        error_code="TASK_TIMEOUT",
                        error_message="Stopped because bounded task timeout elapsed.",
                        recoverable=True,
                    )
                )
        prev = plan.state.value
        next_plan = replace(
            plan.transition(
                ExecutionState.TIMED_OUT,
                self._now_ms_fn(),
                f"Execution timed out after {plan.max_duration_seconds:.1f}s.",
            ),
            steps=tuple(updated),
            pending_confirmation=None,
        )
        emit(None, "TASK_TIMED_OUT", prev, next_plan.state.value, "Task timed out cleanly.")
        return next_plan

    def _finalize_plan(
        self,
        plan: TaskPlan,
        emit: Callable[[str | None, str, str | None, str | None, str], None],
    ) -> TaskPlan:
        completed = [s for s in plan.steps if s.state == ExecutionState.COMPLETED]
        failed = [s for s in plan.steps if s.state == ExecutionState.FAILED]
        cancelled = [s for s in plan.steps if s.state == ExecutionState.CANCELLED]
        unrun = [s for s in plan.steps if s.state not in TERMINAL_STATES]

        updated_steps = list(plan.steps)
        if failed and unrun:
            # Mark blocked downstream steps clearly as CANCELLED due to failed dependency
            updated_steps = [
                replace(
                    s,
                    state=ExecutionState.CANCELLED,
                    error_code="DEPENDENCY_FAILED",
                    error_message="Skipped because prerequisite step failed.",
                )
                if s.state not in TERMINAL_STATES
                else s
                for s in updated_steps
            ]

        prev = plan.state.value
        if len(completed) == len(plan.steps):
            summary = f"All {len(completed)} step(s) completed."
            final_plan = replace(
                plan.transition(ExecutionState.COMPLETED, self._now_ms_fn(), summary),
                steps=tuple(updated_steps),
                pending_confirmation=None,
            )
            emit(None, "TASK_COMPLETED", prev, final_plan.state.value, summary)
            return final_plan

        if completed and (failed or cancelled or unrun):
            summary = f"Partially completed: {len(completed)} succeeded, {len(failed)} failed, {len(plan.steps) - len(completed) - len(failed)} not run."
            final_plan = replace(
                plan.transition(ExecutionState.PARTIALLY_COMPLETED, self._now_ms_fn(), summary),
                steps=tuple(updated_steps),
                pending_confirmation=None,
                failure_recovery_note="Retryable failed steps can be re-run without re-executing completed steps.",
            )
            emit(None, "TASK_PARTIALLY_COMPLETED", prev, final_plan.state.value, summary)
            return final_plan

        summary = failed[0].error_message if failed else "Task could not complete."
        final_plan = replace(
            plan.transition(ExecutionState.FAILED, self._now_ms_fn(), summary),
            steps=tuple(updated_steps),
            pending_confirmation=None,
            failure_recovery_note="Inspect failed step details or retry if transient.",
        )
        emit(None, "TASK_FAILED", prev, final_plan.state.value, summary)
        return final_plan
