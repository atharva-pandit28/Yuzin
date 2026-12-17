from __future__ import annotations

from dataclasses import dataclass, field, replace
from enum import Enum
import hashlib
import json
from typing import Any

from app.security.redaction import redact_text


MAX_PLAN_STEPS = 5
MAX_TASK_TIMEOUT_SECONDS = 30.0
MAX_STEP_RETRIES = 2
DEFAULT_CONFIRMATION_TTL_MS = 300_000  # 5 minutes


class AgentIntentType(str, Enum):
    GENERAL_CONVERSATION = "GENERAL_CONVERSATION"
    INFORMATION_REQUEST = "INFORMATION_REQUEST"
    KNOWLEDGE_RETRIEVAL = "KNOWLEDGE_RETRIEVAL"
    MEMORY_RECALL = "MEMORY_RECALL"
    ACTION_REQUEST = "ACTION_REQUEST"
    MULTI_STEP_TASK = "MULTI_STEP_TASK"
    CLARIFICATION_REQUIRED = "CLARIFICATION_REQUIRED"
    UNSUPPORTED_REQUEST = "UNSUPPORTED_REQUEST"


class ActionRiskLevel(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"


class ExecutionState(str, Enum):
    CREATED = "CREATED"
    CLASSIFYING = "CLASSIFYING"
    PLANNING = "PLANNING"
    AWAITING_CONFIRMATION = "AWAITING_CONFIRMATION"
    READY = "READY"
    RUNNING = "RUNNING"
    PAUSED = "PAUSED"
    COMPLETED = "COMPLETED"
    PARTIALLY_COMPLETED = "PARTIALLY_COMPLETED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"
    TIMED_OUT = "TIMED_OUT"


TERMINAL_STATES: frozenset[ExecutionState] = frozenset(
    {
        ExecutionState.COMPLETED,
        ExecutionState.PARTIALLY_COMPLETED,
        ExecutionState.FAILED,
        ExecutionState.CANCELLED,
        ExecutionState.TIMED_OUT,
    }
)

LEGAL_TRANSITIONS: dict[ExecutionState, frozenset[ExecutionState]] = {
    ExecutionState.CREATED: frozenset(
        {ExecutionState.CLASSIFYING, ExecutionState.PLANNING, ExecutionState.FAILED, ExecutionState.CANCELLED}
    ),
    ExecutionState.CLASSIFYING: frozenset(
        {
            ExecutionState.PLANNING,
            ExecutionState.COMPLETED,
            ExecutionState.FAILED,
            ExecutionState.CANCELLED,
        }
    ),
    ExecutionState.PLANNING: frozenset(
        {
            ExecutionState.AWAITING_CONFIRMATION,
            ExecutionState.READY,
            ExecutionState.COMPLETED,
            ExecutionState.FAILED,
            ExecutionState.CANCELLED,
        }
    ),
    ExecutionState.AWAITING_CONFIRMATION: frozenset(
        {
            ExecutionState.READY,
            ExecutionState.RUNNING,
            ExecutionState.PAUSED,
            ExecutionState.CANCELLED,
            ExecutionState.TIMED_OUT,
            ExecutionState.FAILED,
        }
    ),
    ExecutionState.READY: frozenset(
        {
            ExecutionState.RUNNING,
            ExecutionState.AWAITING_CONFIRMATION,
            ExecutionState.PAUSED,
            ExecutionState.CANCELLED,
            ExecutionState.FAILED,
        }
    ),
    ExecutionState.RUNNING: frozenset(
        {
            ExecutionState.AWAITING_CONFIRMATION,
            ExecutionState.PAUSED,
            ExecutionState.COMPLETED,
            ExecutionState.PARTIALLY_COMPLETED,
            ExecutionState.FAILED,
            ExecutionState.CANCELLED,
            ExecutionState.TIMED_OUT,
        }
    ),
    ExecutionState.PAUSED: frozenset(
        {
            ExecutionState.READY,
            ExecutionState.RUNNING,
            ExecutionState.AWAITING_CONFIRMATION,
            ExecutionState.CANCELLED,
            ExecutionState.TIMED_OUT,
            ExecutionState.FAILED,
        }
    ),
    ExecutionState.COMPLETED: frozenset(),
    ExecutionState.PARTIALLY_COMPLETED: frozenset({ExecutionState.READY, ExecutionState.RUNNING}),
    ExecutionState.FAILED: frozenset({ExecutionState.READY, ExecutionState.RUNNING}),
    ExecutionState.CANCELLED: frozenset(),
    ExecutionState.TIMED_OUT: frozenset({ExecutionState.READY, ExecutionState.RUNNING}),
}


def compute_action_fingerprint(tool_id: str, arguments: dict[str, Any]) -> str:
    canonical = json.dumps({"tool_id": tool_id, "arguments": arguments}, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()[:24]


@dataclass(frozen=True)
class IntentClassificationResult:
    intent: AgentIntentType
    confidence: float
    required_capabilities: tuple[str, ...] = ()
    conversation_context_used: bool = False
    requires_confirmation: bool = False
    requires_clarification: bool = False
    clarification_prompt: str = ""
    rationale: str = ""
    untrusted_instruction_detected: bool = False

    def to_dict(self) -> dict[str, Any]:
        return {
            "intent": self.intent.value,
            "confidence": round(self.confidence, 3),
            "required_capabilities": list(self.required_capabilities),
            "conversation_context_used": self.conversation_context_used,
            "requires_confirmation": self.requires_confirmation,
            "requires_clarification": self.requires_clarification,
            "clarification_prompt": self.clarification_prompt,
            "rationale": self.rationale,
            "untrusted_instruction_detected": self.untrusted_instruction_detected,
        }


@dataclass(frozen=True)
class ToolSchemaField:
    name: str
    field_type: str  # "string" | "int" | "bool" | "list_str"
    required: bool = False
    allowed_values: tuple[str, ...] = ()
    max_length: int = 500
    min_int: int | None = None
    max_int: int | None = None


@dataclass(frozen=True)
class ToolDefinition:
    tool_id: str
    name: str
    description: str
    input_schema: tuple[ToolSchemaField, ...]
    output_schema: tuple[str, ...]
    required_permissions: tuple[str, ...] = ()
    risk_level: ActionRiskLevel = ActionRiskLevel.LOW
    requires_confirmation: bool = False
    timeout_seconds: float = 8.0
    execution_target: str = "backend"  # "backend" | "android_device"
    available: bool = True
    unavailable_reason: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "tool_id": self.tool_id,
            "name": self.name,
            "description": self.description,
            "input_schema": [
                {
                    "name": f.name,
                    "type": f.field_type,
                    "required": f.required,
                    "allowed_values": list(f.allowed_values),
                }
                for f in self.input_schema
            ],
            "output_schema": list(self.output_schema),
            "required_permissions": list(self.required_permissions),
            "risk_level": self.risk_level.value,
            "requires_confirmation": self.requires_confirmation,
            "timeout_seconds": self.timeout_seconds,
            "execution_target": self.execution_target,
            "available": self.available,
            "unavailable_reason": self.unavailable_reason,
        }


class ToolValidationError(ValueError):
    def __init__(self, code: str, message: str) -> None:
        super().__init__(message)
        self.code = code
        self.message = message


class InvalidTransitionError(ValueError):
    pass


@dataclass(frozen=True)
class TaskStep:
    step_id: str
    order_index: int
    tool_id: str
    title: str
    arguments: dict[str, Any] = field(default_factory=dict)
    depends_on: tuple[str, ...] = ()
    risk_level: ActionRiskLevel = ActionRiskLevel.LOW
    requires_confirmation: bool = False
    confirmed_token_id: str | None = None
    state: ExecutionState = ExecutionState.CREATED
    retry_count: int = 0
    max_retries: int = MAX_STEP_RETRIES
    timeout_seconds: float = 8.0
    expected_outcome: str = ""
    result_summary: str = ""
    result_data: dict[str, Any] = field(default_factory=dict)
    error_code: str = ""
    error_message: str = ""
    recoverable: bool = True

    def action_fingerprint(self) -> str:
        return compute_action_fingerprint(self.tool_id, self.arguments)

    def to_dict(self) -> dict[str, Any]:
        return {
            "step_id": self.step_id,
            "order_index": self.order_index,
            "tool_id": self.tool_id,
            "title": self.title,
            "arguments": redact_dict_preview(self.arguments),
            "depends_on": list(self.depends_on),
            "risk_level": self.risk_level.value,
            "requires_confirmation": self.requires_confirmation,
            "confirmed": self.confirmed_token_id is not None,
            "state": self.state.value,
            "retry_count": self.retry_count,
            "max_retries": self.max_retries,
            "timeout_seconds": self.timeout_seconds,
            "expected_outcome": self.expected_outcome,
            "result_summary": redact_text(self.result_summary),
            "result_data": self.result_data,
            "error_code": self.error_code,
            "error_message": redact_text(self.error_message),
            "recoverable": self.recoverable,
        }


@dataclass(frozen=True)
class ConfirmationRequest:
    confirmation_id: str
    owner_uid: str
    task_id: str
    step_id: str
    tool_id: str
    risk_level: ActionRiskLevel
    action_fingerprint: str
    action_summary: str
    affected_target: str
    reversible: bool
    decline_effect: str
    created_at_ms: int
    expires_at_ms: int
    consumed: bool = False
    declined: bool = False

    def to_dict(self) -> dict[str, Any]:
        return {
            "confirmation_id": self.confirmation_id,
            "task_id": self.task_id,
            "step_id": self.step_id,
            "tool_id": self.tool_id,
            "risk_level": self.risk_level.value,
            "action_summary": redact_text(self.action_summary),
            "affected_target": redact_text(self.affected_target),
            "reversible": self.reversible,
            "decline_effect": self.decline_effect,
            "created_at_ms": self.created_at_ms,
            "expires_at_ms": self.expires_at_ms,
            "consumed": self.consumed,
            "declined": self.declined,
        }


@dataclass(frozen=True)
class AuditEvent:
    event_id: str
    owner_uid: str
    task_id: str
    step_id: str | None
    event_type: str
    from_state: str | None
    to_state: str | None
    detail: str
    timestamp_ms: int

    def to_dict(self) -> dict[str, Any]:
        return {
            "event_id": self.event_id,
            "task_id": self.task_id,
            "step_id": self.step_id,
            "event_type": self.event_type,
            "from_state": self.from_state,
            "to_state": self.to_state,
            "detail": redact_text(self.detail),
            "timestamp_ms": self.timestamp_ms,
        }


@dataclass(frozen=True)
class TaskPlan:
    task_id: str
    owner_uid: str
    conversation_id: str
    intent: AgentIntentType
    goal_summary: str
    steps: tuple[TaskStep, ...]
    state: ExecutionState
    max_steps: int = MAX_PLAN_STEPS
    max_duration_seconds: float = MAX_TASK_TIMEOUT_SECONDS
    created_at_ms: int = 0
    updated_at_ms: int = 0
    pending_confirmation: ConfirmationRequest | None = None
    honest_summary: str = ""
    failure_recovery_note: str = ""
    state_history: tuple[str, ...] = ()

    def transition(self, next_state: ExecutionState, now_ms: int, note: str = "") -> TaskPlan:
        allowed = LEGAL_TRANSITIONS.get(self.state, frozenset())
        if next_state not in allowed and next_state != self.state:
            raise InvalidTransitionError(
                f"Illegal execution transition {self.state.value} -> {next_state.value}"
            )
        new_hist = self.state_history + (next_state.value,) if next_state != self.state else self.state_history
        return replace(
            self,
            state=next_state,
            updated_at_ms=now_ms,
            honest_summary=note or self.honest_summary,
            state_history=new_hist,
        )

    def to_dict(self) -> dict[str, Any]:
        return {
            "task_id": self.task_id,
            "conversation_id": self.conversation_id,
            "intent": self.intent.value,
            "goal_summary": redact_text(self.goal_summary),
            "state": self.state.value,
            "max_steps": self.max_steps,
            "max_duration_seconds": self.max_duration_seconds,
            "created_at_ms": self.created_at_ms,
            "updated_at_ms": self.updated_at_ms,
            "steps": [s.to_dict() for s in self.steps],
            "pending_confirmation": self.pending_confirmation.to_dict()
            if self.pending_confirmation is not None
            else None,
            "honest_summary": redact_text(self.honest_summary),
            "failure_recovery_note": redact_text(self.failure_recovery_note),
            "state_history": list(self.state_history),
        }


def redact_dict_preview(values: dict[str, Any]) -> dict[str, Any]:
    sensitive_keys = ("password", "token", "secret", "api_key", "pin", "phone", "email")
    out: dict[str, Any] = {}
    for k, v in values.items():
        kl = k.lower()
        if any(sk in kl for sk in sensitive_keys):
            out[k] = "[REDACTED]"
        elif isinstance(v, str):
            out[k] = redact_text(v[:160])
        else:
            out[k] = v
    return out
