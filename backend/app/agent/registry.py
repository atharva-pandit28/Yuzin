from __future__ import annotations

from typing import Any

from app.agent.models import ActionRiskLevel, ToolDefinition, ToolSchemaField, ToolValidationError


class AgentToolRegistry:
    """
    Centralized tool registry enforcing strict schemas, explicit risk tiers,
    permission declarations, timeouts, and truthful execution availability.
    Never registers arbitrary shell, code-exec, file, or network tools.
    """

    def __init__(self) -> None:
        self._tools: dict[str, ToolDefinition] = {}
        self._register_defaults()

    def _register_defaults(self) -> None:
        defaults = [
            ToolDefinition(
                tool_id="knowledge.search",
                name="Search Knowledge Library",
                description="Search approved documents in the owner's personal knowledge library.",
                input_schema=(
                    ToolSchemaField("query", "string", required=True, max_length=240),
                    ToolSchemaField("top_k", "int", required=False, min_int=1, max_int=10),
                    ToolSchemaField("collection_id", "string", required=False, max_length=80),
                ),
                output_schema=("passages", "citations", "count"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=6.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="knowledge.grounded_query",
                name="Grounded Knowledge Query",
                description="Retrieve evidence and answer guidance grounded strictly in indexed documents.",
                input_schema=(
                    ToolSchemaField("query", "string", required=True, max_length=240),
                    ToolSchemaField("top_k", "int", required=False, min_int=1, max_int=10),
                ),
                output_schema=("grounded", "answer_guidance", "citations"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=8.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="memory.search",
                name="Search Approved Memories",
                description="Retrieve relevant user-approved long-term memories without leaking other owners.",
                input_schema=(
                    ToolSchemaField("query", "string", required=True, max_length=200),
                    ToolSchemaField("top_k", "int", required=False, min_int=1, max_int=10),
                ),
                output_schema=("memories", "count"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=5.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="conversation.analyze",
                name="Conversation & Emotion Signal Analysis",
                description="Inspect emotional cue and language adaptation signals conservatively.",
                input_schema=(
                    ToolSchemaField("message", "string", required=True, max_length=600),
                ),
                output_schema=("emotion", "tone_recommendation", "effective_language"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=4.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="conversation.summarize",
                name="Summarize Session Turns",
                description="Create a concise bounded summary from provided session turns.",
                input_schema=(
                    ToolSchemaField("turns", "list_str", required=False, max_length=300),
                    ToolSchemaField("focus", "string", required=False, max_length=120),
                ),
                output_schema=("summary", "turn_count"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=5.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="research.investigate",
                name="Grounded Research Investigation",
                description="Run bounded multi-source verification and citation-grounded synthesis.",
                input_schema=(
                    ToolSchemaField("query", "string", required=True, max_length=300),
                    ToolSchemaField("force_research", "bool", required=False),
                ),
                output_schema=("answer_markdown", "overall_evidence_status", "sources", "claims"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=12.0,
                execution_target="backend",
                available=True,
            ),
            # Android device capabilities: schema-registered cleanly, marked android_device target
            ToolDefinition(
                tool_id="timer.create",
                name="Set Countdown Timer",
                description="Start a countdown timer on the Android device.",
                input_schema=(
                    ToolSchemaField("duration_seconds", "int", required=True, min_int=1, max_int=86400),
                    ToolSchemaField("label", "string", required=False, max_length=80),
                ),
                output_schema=("status", "timer_label"),
                required_permissions=("com.android.alarm.permission.SET_ALARM",),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=True,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device, not on stateless backend server.",
            ),
            ToolDefinition(
                tool_id="note.create",
                name="Create Local Note",
                description="Save a persistent note inside the owner's Room v16 database on Android.",
                input_schema=(
                    ToolSchemaField("title", "string", required=False, max_length=120),
                    ToolSchemaField("content", "string", required=True, max_length=2000),
                ),
                output_schema=("note_id", "title"),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=True,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device against local Room storage.",
            ),
            ToolDefinition(
                tool_id="note.manage",
                name="Manage Saved Notes",
                description="List, search, edit, or delete saved notes on Android.",
                input_schema=(
                    ToolSchemaField(
                        "operation",
                        "string",
                        required=True,
                        allowed_values=("LIST", "SEARCH", "EDIT", "DELETE"),
                    ),
                    ToolSchemaField("query", "string", required=False, max_length=160),
                    ToolSchemaField("content", "string", required=False, max_length=2000),
                ),
                output_schema=("notes", "status"),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=False,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device against local Room storage.",
            ),
            ToolDefinition(
                tool_id="task.manage",
                name="Manage To-Do Tasks",
                description="Add, list, edit, start, reschedule, prioritize, complete, cancel, or delete owner tasks on Android.",
                input_schema=(
                    ToolSchemaField(
                        "operation",
                        "string",
                        required=True,
                        allowed_values=(
                            "ADD", "LIST", "COMPLETE", "EDIT", "START",
                            "CANCEL", "RESCHEDULE", "SET_PRIORITY", "DELETE",
                        ),
                    ),
                    ToolSchemaField("title", "string", required=False, max_length=200),
                    ToolSchemaField("priority", "string", required=False, allowed_values=("LOW", "MEDIUM", "HIGH", "URGENT")),
                    ToolSchemaField("due_time", "string", required=False, max_length=64),
                ),
                output_schema=("tasks", "status"),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=False,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device against local Room v16 storage.",
            ),
            ToolDefinition(
                tool_id="assistant.plan_day",
                name="Build Daily Plan",
                description="Produce a deterministic priority-ordered daily plan distinguishing actual events from suggested task slots.",
                input_schema=(
                    ToolSchemaField("available_start_ms", "int", required=False, min_int=0),
                    ToolSchemaField("available_end_ms", "int", required=False, min_int=0),
                ),
                output_schema=("actual_events", "overdue_carryover", "suggested_slots", "conflicts"),
                risk_level=ActionRiskLevel.LOW,
                requires_confirmation=False,
                timeout_seconds=4.0,
                execution_target="backend",
                available=True,
            ),
            ToolDefinition(
                tool_id="reminder.create",
                name="Schedule Reminder",
                description="Schedule a persistent reminder with alarm/notification on Android.",
                input_schema=(
                    ToolSchemaField("title", "string", required=True, max_length=200),
                    ToolSchemaField("due_time", "string", required=False, max_length=64),
                    ToolSchemaField("recurrence_rule", "string", required=False, max_length=48),
                ),
                output_schema=("reminder_id", "status"),
                required_permissions=("com.android.alarm.permission.SET_ALARM",),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=True,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device scheduler.",
            ),
            ToolDefinition(
                tool_id="reminder.manage",
                name="Manage Reminders",
                description="List, edit, snooze, repeat, complete, or cancel scheduled reminders on Android.",
                input_schema=(
                    ToolSchemaField(
                        "operation",
                        "string",
                        required=True,
                        allowed_values=("LIST", "EDIT", "SNOOZE", "REPEAT_OR_SNOOZE", "COMPLETE", "CANCEL"),
                    ),
                    ToolSchemaField("query", "string", required=False, max_length=200),
                    ToolSchemaField("due_time", "string", required=False, max_length=64),
                    ToolSchemaField("snooze_minutes", "int", required=False, min_int=1, max_int=1440),
                    ToolSchemaField("scope", "string", required=False, max_length=32),
                ),
                output_schema=("reminders", "status"),
                required_permissions=("com.android.alarm.permission.SET_ALARM",),
                risk_level=ActionRiskLevel.MEDIUM,
                requires_confirmation=False,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device reminder scheduler.",
            ),
            ToolDefinition(
                tool_id="system.share_text",
                name="Share Text Externally",
                description="Open Android share sheet to send text outside Yuzin (always HIGH risk).",
                input_schema=(
                    ToolSchemaField("text", "string", required=True, max_length=2000),
                    ToolSchemaField("title", "string", required=False, max_length=120),
                ),
                output_schema=("status",),
                risk_level=ActionRiskLevel.HIGH,
                requires_confirmation=True,
                timeout_seconds=6.0,
                execution_target="android_device",
                available=False,
                unavailable_reason="Executed on Android client device share sheet.",
            ),
        ]
        for tool in defaults:
            self._tools[tool.tool_id] = tool

    def list_tools(self) -> list[ToolDefinition]:
        return list(self._tools.values())

    def get(self, tool_id: str) -> ToolDefinition | None:
        return self._tools.get(tool_id)

    def validate_arguments(self, tool_id: str, arguments: dict[str, Any]) -> ToolDefinition:
        tool = self._tools.get(tool_id)
        if tool is None:
            raise ToolValidationError("UNKNOWN_TOOL", f"Tool '{tool_id}' is not registered.")
        if not isinstance(arguments, dict):
            raise ToolValidationError("INVALID_TOOL_ARGUMENTS", "Tool arguments must be an object.")

        schema_by_name = {f.name: f for f in tool.input_schema}
        for unknown_key in arguments.keys():
            if unknown_key not in schema_by_name:
                raise ToolValidationError(
                    "UNEXPECTED_ARGUMENT",
                    f"Argument '{unknown_key}' is not declared in schema for '{tool_id}'.",
                )

        for field in tool.input_schema:
            present = field.name in arguments and arguments[field.name] is not None
            if field.required and not present:
                raise ToolValidationError(
                    "MISSING_REQUIRED_ARGUMENT",
                    f"Tool '{tool_id}' requires argument '{field.name}'.",
                )
            if not present:
                continue
            val = arguments[field.name]
            if field.field_type == "string":
                if not isinstance(val, str) or not val.strip():
                    raise ToolValidationError(
                        "INVALID_STRING_ARGUMENT",
                        f"Argument '{field.name}' must be a non-empty string.",
                    )
                if len(val) > field.max_length:
                    raise ToolValidationError(
                        "ARGUMENT_TOO_LONG",
                        f"Argument '{field.name}' exceeds max length {field.max_length}.",
                    )
                if field.allowed_values and val.upper() not in field.allowed_values:
                    raise ToolValidationError(
                        "DISALLOWED_ENUM_VALUE",
                        f"Argument '{field.name}' must be one of {field.allowed_values}.",
                    )
            elif field.field_type == "int":
                if isinstance(val, bool) or not isinstance(val, int):
                    raise ToolValidationError(
                        "INVALID_INT_ARGUMENT",
                        f"Argument '{field.name}' must be an integer.",
                    )
                if field.min_int is not None and val < field.min_int:
                    raise ToolValidationError(
                        "ARGUMENT_OUT_OF_RANGE",
                        f"Argument '{field.name}' must be >= {field.min_int}.",
                    )
                if field.max_int is not None and val > field.max_int:
                    raise ToolValidationError(
                        "ARGUMENT_OUT_OF_RANGE",
                        f"Argument '{field.name}' must be <= {field.max_int}.",
                    )
            elif field.field_type == "bool":
                if not isinstance(val, bool):
                    raise ToolValidationError(
                        "INVALID_BOOL_ARGUMENT",
                        f"Argument '{field.name}' must be boolean.",
                    )
            elif field.field_type == "list_str":
                if not isinstance(val, list) or not all(isinstance(item, str) for item in val):
                    raise ToolValidationError(
                        "INVALID_LIST_ARGUMENT",
                        f"Argument '{field.name}' must be an array of strings.",
                    )
                if len(val) > 20:
                    raise ToolValidationError(
                        "LIST_TOO_LARGE",
                        f"Argument '{field.name}' exceeds max 20 items.",
                    )
        return tool
