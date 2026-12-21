from __future__ import annotations

import re
from typing import Any
import uuid

from app.agent.models import (
    AgentIntentType,
    ExecutionState,
    IntentClassificationResult,
    MAX_PLAN_STEPS,
    MAX_STEP_RETRIES,
    MAX_TASK_TIMEOUT_SECONDS,
    TaskPlan,
    TaskStep,
    ToolValidationError,
)
from app.agent.registry import AgentToolRegistry
from app.agent.safety import ActionSafetyEngine
from app.core.errors import BadRequestError


class BoundedTaskPlanner:
    """
    Bounded task planner validating explicit step limits, DAG dependency acyclicity,
    tool schema validity, and safety classification prior to execution.
    """

    def __init__(self, registry: AgentToolRegistry, safety: ActionSafetyEngine) -> None:
        self._registry = registry
        self._safety = safety

    def build_plan(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        user_message: str,
        classification: IntentClassificationResult,
        proposed_steps: list[dict[str, Any]] | None = None,
        now_ms: int,
        task_id: str | None = None,
    ) -> TaskPlan:
        resolved_task_id = (task_id or f"tsk_{uuid.uuid4().hex[:14]}").strip()

        raw_specs = proposed_steps if proposed_steps is not None else self._decompose_prompt(user_message, classification)
        if not raw_specs:
            raise BadRequestError(
                "EMPTY_PLAN",
                "Could not build an executable tool plan from this request.",
            )
        if len(raw_specs) > MAX_PLAN_STEPS:
            raise BadRequestError(
                "PLAN_STEP_LIMIT_EXCEEDED",
                f"Task plan exceeds bounded limit of {MAX_PLAN_STEPS} steps (requested {len(raw_specs)}).",
            )

        steps: list[TaskStep] = []
        seen_ids: set[str] = set()
        for idx, spec in enumerate(raw_specs):
            if not isinstance(spec, dict):
                raise BadRequestError("INVALID_STEP_SPEC", "Each plan step must be an object.")
            step_id = str(spec.get("step_id") or f"step_{idx + 1}").strip()
            if not step_id or step_id in seen_ids:
                raise BadRequestError("DUPLICATE_STEP_ID", f"Step ID '{step_id}' is missing or duplicated.")
            seen_ids.add(step_id)

            tool_id = str(spec.get("tool_id") or "").strip()
            arguments = spec.get("arguments") or {}
            try:
                tool = self._registry.validate_arguments(tool_id, arguments)
            except ToolValidationError as exc:
                raise BadRequestError(exc.code, exc.message) from exc

            raw_deps = spec.get("depends_on") or []
            if not isinstance(raw_deps, list):
                raise BadRequestError("INVALID_DEPENDENCIES", "depends_on must be an array of step_id strings.")
            depends_on = tuple(str(d).strip() for d in raw_deps if str(d).strip())

            effective_risk = self._safety.resolve_effective_risk(tool, arguments)
            requires_conf = self._safety.step_requires_confirmation(owner_uid, effective_risk)
            requested_timeout = float(spec.get("timeout_seconds") or tool.timeout_seconds)
            bounded_timeout = max(0.2, min(requested_timeout, MAX_TASK_TIMEOUT_SECONDS))
            requested_retries = int(spec.get("max_retries") if spec.get("max_retries") is not None else MAX_STEP_RETRIES)
            bounded_retries = max(0, min(requested_retries, MAX_STEP_RETRIES))
            # Never auto-retry consequential mutations
            if effective_risk.value != "LOW":
                bounded_retries = min(bounded_retries, 1)

            steps.append(
                TaskStep(
                    step_id=step_id,
                    order_index=idx,
                    tool_id=tool_id,
                    title=str(spec.get("title") or tool.name).strip(),
                    arguments=dict(arguments),
                    depends_on=depends_on,
                    risk_level=effective_risk,
                    requires_confirmation=requires_conf,
                    state=ExecutionState.CREATED,
                    max_retries=bounded_retries,
                    timeout_seconds=bounded_timeout,
                    expected_outcome=str(spec.get("expected_outcome") or tool.description).strip(),
                )
            )

        self._validate_dag(steps)

        return TaskPlan(
            task_id=resolved_task_id,
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            intent=classification.intent,
            goal_summary=user_message.strip()[:220],
            steps=tuple(steps),
            state=ExecutionState.PLANNING,
            max_steps=MAX_PLAN_STEPS,
            max_duration_seconds=MAX_TASK_TIMEOUT_SECONDS,
            created_at_ms=now_ms,
            updated_at_ms=now_ms,
            state_history=(ExecutionState.CREATED.value, ExecutionState.CLASSIFYING.value, ExecutionState.PLANNING.value),
        )

    def _validate_dag(self, steps: list[TaskStep]) -> None:
        by_id = {s.step_id: s for s in steps}
        for s in steps:
            for dep in s.depends_on:
                if dep not in by_id:
                    raise BadRequestError(
                        "UNKNOWN_STEP_DEPENDENCY",
                        f"Step '{s.step_id}' depends on unknown step '{dep}'.",
                    )
                if dep == s.step_id:
                    raise BadRequestError(
                        "CYCLIC_STEP_DEPENDENCY",
                        f"Step '{s.step_id}' cannot depend on itself.",
                    )

        visiting: set[str] = set()
        visited: set[str] = set()

        def dfs(node_id: str) -> None:
            if node_id in visiting:
                raise BadRequestError(
                    "CYCLIC_STEP_DEPENDENCY",
                    "Task plan contains a dependency cycle.",
                )
            if node_id in visited:
                return
            visiting.add(node_id)
            for dep in by_id[node_id].depends_on:
                dfs(dep)
            visiting.remove(node_id)
            visited.add(node_id)

        for s in steps:
            dfs(s.step_id)

    def _decompose_prompt(
        self,
        user_message: str,
        classification: IntentClassificationResult,
    ) -> list[dict[str, Any]]:
        if classification.intent in {
            AgentIntentType.GENERAL_CONVERSATION,
            AgentIntentType.INFORMATION_REQUEST,
            AgentIntentType.CLARIFICATION_REQUIRED,
            AgentIntentType.UNSUPPORTED_REQUEST,
        }:
            return []

        raw = user_message.strip()
        clauses = [
            c.strip()
            for c in re.split(r"\b(?:and\s+then|then|and)\b|[;,]", raw, flags=re.IGNORECASE)
            if c.strip()
        ] or [raw]

        planned: list[dict[str, Any]] = []
        last_read_step_ids: list[str] = []

        for clause in clauses:
            if len(planned) >= MAX_PLAN_STEPS:
                raise BadRequestError(
                    "PLAN_STEP_LIMIT_EXCEEDED",
                    f"Request decomposes into more than {MAX_PLAN_STEPS} bounded steps.",
                )
            cl = clause.lower()
            step_num = len(planned) + 1
            sid = f"step_{step_num}"

            if re.search(r"\b(knowledge|documents?|docs?|library)\b", cl):
                query_text = re.sub(
                    r"(?i)^(search|check|look\s+up|find\s+in|from)\s+(?:my\s+)?(?:knowledge(?:\s+library)?|documents?|docs?|library)\s*(?:for|about)?\s*",
                    "",
                    clause,
                ).strip() or clause
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "knowledge.search",
                        "title": f"Search knowledge library for '{query_text[:48]}'",
                        "arguments": {"query": query_text[:200], "top_k": 5},
                        "depends_on": [],
                        "expected_outcome": "Relevant grounded passages with document citations.",
                    }
                )
                last_read_step_ids.append(sid)
            elif re.search(r"\b(remember|memor(?:y|ies)|recall)\b", cl):
                q = re.sub(r"(?i)^(check|search|what\s+do\s+you\s+remember(?:\s+about)?)\s*", "", clause).strip() or clause
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "memory.search",
                        "title": f"Recall approved memories matching '{q[:48]}'",
                        "arguments": {"query": q[:180], "top_k": 5},
                        "depends_on": [],
                        "expected_outcome": "Relevant owner-approved conversational memories.",
                    }
                )
                last_read_step_ids.append(sid)
            elif re.search(r"\bsummariz", cl):
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "conversation.summarize",
                        "title": "Summarize current conversation context",
                        "arguments": {"focus": clause[:100]},
                        "depends_on": [],
                        "expected_outcome": "Concise summary of key points.",
                    }
                )
                last_read_step_ids.append(sid)
            elif re.search(r"\btimer\b", cl):
                m = re.search(r"(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?)", cl)
                secs = 300
                if m:
                    num = int(m.group(1))
                    unit = m.group(2)
                    if unit.startswith("h"):
                        secs = num * 3600
                    elif unit.startswith("m"):
                        secs = num * 60
                    else:
                        secs = num
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "timer.create",
                        "title": f"Set {max(1, secs)}s timer",
                        "arguments": {"duration_seconds": max(1, secs), "label": "Yuzin Timer"},
                        "depends_on": list(last_read_step_ids[-1:]) if last_read_step_ids else [],
                        "expected_outcome": "Countdown timer scheduled.",
                    }
                )
            elif re.search(r"\b(tasks?|to-?dos?)\b", cl):
                op = "DELETE" if re.search(r"\b(delete|remove)\b", cl) else ("LIST" if re.search(r"\b(list|show)\b", cl) else "ADD")
                title = re.sub(r"(?i)\b(add|create|delete|remove|complete|list|show|task|to-?do|to\s+my)\b", "", clause).strip()
                args: dict[str, Any] = {"operation": op}
                if op != "LIST":
                    args["title"] = title[:160] or clause[:160]
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "task.manage",
                        "title": f"{op.title()} task: {args.get('title', 'list')}",
                        "arguments": args,
                        "depends_on": list(last_read_step_ids[-1:]) if (op == "ADD" and last_read_step_ids) else [],
                        "expected_outcome": f"Task operation {op} applied.",
                    }
                )
            elif re.search(r"\bnotes?\b", cl):
                if re.search(r"\b(delete|remove)\b", cl):
                    q = re.sub(r"(?i)\b(delete|remove|my|note|notes|called|titled)\b", "", clause).strip() or clause
                    planned.append(
                        {
                            "step_id": sid,
                            "tool_id": "note.manage",
                            "title": f"Delete note matching '{q[:48]}'",
                            "arguments": {"operation": "DELETE", "query": q[:140]},
                            "depends_on": [],
                            "expected_outcome": "Target note deleted after confirmation.",
                        }
                    )
                elif re.search(r"\b(find|search|list)\b", cl):
                    op = "LIST" if re.search(r"\blist\b", cl) and not re.search(r"\babout\b", cl) else "SEARCH"
                    q = re.sub(r"(?i)\b(find|search|list|my|notes?|about|for)\b", "", clause).strip()
                    args = {"operation": op}
                    if q:
                        args["query"] = q[:140]
                    planned.append(
                        {
                            "step_id": sid,
                            "tool_id": "note.manage",
                            "title": f"{op.title()} saved notes",
                            "arguments": args,
                            "depends_on": [],
                            "expected_outcome": "Matching saved notes.",
                        }
                    )
                    last_read_step_ids.append(sid)
                else:
                    content = re.sub(r"(?i)\b(save|create|write|take|add|a|this|as|note|in\s+my\s+notes?)\b", "", clause).strip() or clause
                    planned.append(
                        {
                            "step_id": sid,
                            "tool_id": "note.create",
                            "title": f"Save note '{content[:48]}'",
                            "arguments": {"title": "Agent Note", "content": content[:1500]},
                            "depends_on": list(last_read_step_ids[-1:]) if last_read_step_ids else [],
                            "expected_outcome": "Note saved.",
                        }
                    )
            elif re.search(r"\bshare\b", cl):
                txt = re.sub(r"(?i)^share\s+(?:this\s+(?:text|message|note)|my\s+note)?\s*:?\s*", "", clause).strip() or clause
                planned.append(
                    {
                        "step_id": sid,
                        "tool_id": "system.share_text",
                        "title": "Share text externally",
                        "arguments": {"text": txt[:1500], "title": "Shared from Yuzin"},
                        "depends_on": list(last_read_step_ids[-1:]) if last_read_step_ids else [],
                        "expected_outcome": "Text shared via system share sheet after confirmation.",
                    }
                )
            elif re.search(r"\bremind", cl):
                step_spec = self._plan_reminder_clause(sid, clause, cl)
                planned.append(step_spec)
                if step_spec["arguments"].get("operation") == "LIST":
                    last_read_step_ids.append(sid)

        if not planned and classification.intent == AgentIntentType.KNOWLEDGE_RETRIEVAL:
            planned.append(
                {
                    "step_id": "step_1",
                    "tool_id": "knowledge.search",
                    "title": "Search knowledge library",
                    "arguments": {"query": raw[:200], "top_k": 5},
                    "depends_on": [],
                }
            )
        elif not planned and classification.intent == AgentIntentType.MEMORY_RECALL:
            planned.append(
                {
                    "step_id": "step_1",
                    "tool_id": "memory.search",
                    "title": "Search approved memories",
                    "arguments": {"query": raw[:180], "top_k": 5},
                    "depends_on": [],
                }
            )
        return planned

    def _plan_reminder_clause(self, step_id: str, clause: str, cl: str) -> dict[str, Any]:
        # 1. List reminders
        if re.search(r"\b(list|show|what\s+are)\b.*\breminders?\b", cl):
            scope = "MISSED" if "missed" in cl else ("COMPLETED" if "completed" in cl else "UPCOMING")
            return {
                "step_id": step_id,
                "tool_id": "reminder.manage",
                "title": f"List {scope.lower()} reminders",
                "arguments": {"operation": "LIST", "scope": scope},
                "depends_on": [],
                "expected_outcome": "Matching scheduled reminders returned.",
            }

        # 2. Repeat / Remind me again / Snooze
        if re.search(r"\b(remind\s+me\s+again|snooze)\b", cl):
            op = "REPEAT_OR_SNOOZE" if "again" in cl else "SNOOZE"
            mins = 15
            m = re.search(r"\b(?:in|for)\s+(\d+)\s*(minutes?|mins?|hours?|hrs?)\b", cl)
            if m:
                amount = int(m.group(1))
                mins = amount * 60 if m.group(2).startswith("h") else amount
            mins = max(1, min(1440, mins))
            args: dict[str, Any] = {"operation": op, "snooze_minutes": mins}
            about_m = re.search(r"\b(?:about|for)\s+(.+?)(?:\s+in\s+\d+|\s*$)", clause, flags=re.IGNORECASE)
            if about_m:
                q = about_m.group(1).strip(" .?!\"'")
                if q and not re.match(r"^(?:the|this|that|last)\s+reminder$", q, flags=re.IGNORECASE):
                    args["query"] = q[:120]
            return {
                "step_id": step_id,
                "tool_id": "reminder.manage",
                "title": f"Snooze reminder for {mins}m",
                "arguments": args,
                "depends_on": [],
                "expected_outcome": "Reminder rescheduled cleanly for requested snooze interval.",
            }

        # 3. Cancel / Delete reminders
        if re.search(r"\b(cancel|delete|remove)\b.*\breminders?\b", cl):
            scope = "ALL" if re.search(r"\ball\b", cl) else "UPCOMING"
            q = re.sub(r"(?i)\b(cancel|delete|remove|all|my|the|reminders?|for|about)\b", "", clause).strip(" .?!")
            args = {"operation": "CANCEL", "scope": scope}
            if q:
                args["query"] = q[:120]
            return {
                "step_id": step_id,
                "tool_id": "reminder.manage",
                "title": "Cancel scheduled reminder" if not q else f"Cancel reminder '{q[:40]}'",
                "arguments": args,
                "depends_on": [],
                "expected_outcome": "Target reminder cancelled and alarm cleared after confirmation.",
            }

        # 4. Complete reminder
        if re.search(r"\b(complete|finish|mark\s+.*\s*done)\b.*\breminders?\b|\bmark\s+my\s+.*\breminder\b.*\bdone\b", cl):
            q = re.sub(r"(?i)\b(complete|finish|mark|as|done|my|the|reminder|reminders)\b", "", clause).strip(" .?!")
            args = {"operation": "COMPLETE"}
            if q:
                args["query"] = q[:120]
            return {
                "step_id": step_id,
                "tool_id": "reminder.manage",
                "title": "Mark reminder completed",
                "arguments": args,
                "depends_on": [],
                "expected_outcome": "Reminder marked completed.",
            }

        # 5. Move / Reschedule / Edit reminder
        if re.search(r"\b(move|reschedule|edit|update|change)\b.*\breminders?\b", cl):
            due_m = re.search(r"\b(?:to|for|at)\s+(.+)$", clause, flags=re.IGNORECASE)
            args = {"operation": "EDIT"}
            if due_m:
                args["due_time"] = due_m.group(1).strip(" .?!")[:64]
            return {
                "step_id": step_id,
                "tool_id": "reminder.manage",
                "title": "Reschedule reminder",
                "arguments": args,
                "depends_on": [],
                "expected_outcome": "Reminder due time updated.",
            }

        # 6. Create reminder (extract recurrence & due time hint)
        recurrence = "NONE"
        days_m = re.search(r"\bevery\s+(\d{1,3})\s+days?\b", cl)
        hours_m = re.search(r"\bevery\s+(\d{1,3})\s+hours?\b", cl)
        if days_m:
            n = max(1, min(365, int(days_m.group(1))))
            recurrence = "DAILY" if n == 1 else f"CUSTOM:DAYS:{n}"
        elif hours_m:
            n = max(1, min(168, int(hours_m.group(1))))
            recurrence = f"CUSTOM:HOURS:{n}"
        elif "weekday" in cl:
            recurrence = "WEEKDAYS"
        elif "every month" in cl or "monthly" in cl:
            recurrence = "MONTHLY"
        elif "every week" in cl or "weekly" in cl:
            recurrence = "WEEKLY"
        elif re.search(r"\b(every\s+morning|every\s+evening|every\s+night|every\s+day|everyday|daily)\b", cl):
            recurrence = "DAILY"

        due_m = re.search(
            r"(?i)(\bin\s+\d+\s*(?:minutes?|mins?|hours?|hrs?|seconds?|secs?)|\b(?:today|tomorrow)\s+(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm)?|\b(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm)|\bevery\s+(?:morning|evening|night|day))",
            clause,
        )
        title = re.sub(r"(?i)^(?:please\s+)?(?:remind\s+me|set\s+a?\s*reminder)\s*", "", clause).strip()
        if due_m:
            title = title.replace(due_m.group(0), " ")
        title = re.sub(r"(?i)\bevery\s+\d{1,3}\s+(?:days?|hours?)\b", " ", title)
        title = re.sub(r"(?i)\b(?:to|about|for)\b\s*", "", title, count=1).strip(" .?!,-:") or clause

        create_args: dict[str, Any] = {"title": title[:160]}
        if due_m:
            create_args["due_time"] = due_m.group(0).strip()[:64]
        if recurrence != "NONE":
            create_args["recurrence_rule"] = recurrence

        return {
            "step_id": step_id,
            "tool_id": "reminder.create",
            "title": f"Create reminder '{title[:48]}'",
            "arguments": create_args,
            "depends_on": [],
            "expected_outcome": "Reminder scheduled.",
        }
