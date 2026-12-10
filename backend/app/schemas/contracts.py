from __future__ import annotations

from dataclasses import dataclass, field
import re
from typing import Any

from app.core.config import BackendSettings
from app.core.errors import BadRequestError, ForbiddenError

SUPPORTED_ROLES = {"user", "assistant"}
_ID_PATTERN = re.compile(r"^[A-Za-z0-9_.\-:]{1,128}$")
_ALLOWED_REQUEST_FIELDS = {
    "contract_version",
    "conversation_id",
    "request_id",
    "message",
    "history",
    "context_metadata",
    "context_limits",
    "preferred_provider",
    "preferred_model",
    "stream",
}
_FORBIDDEN_OWNER_FIELDS = {"uid", "user_id", "owner_id", "authenticated_uid", "ownerId", "userId"}
_ALLOWED_HISTORY_FIELDS = {"role", "content", "timestamp_ms"}
_ALLOWED_LIMITS_FIELDS = {"max_history_turns", "max_history_chars", "max_output_tokens"}


@dataclass(frozen=True)
class ContextTurn:
    role: str
    content: str
    timestamp_ms: int | None = None


@dataclass(frozen=True)
class ContextLimits:
    max_history_turns: int = 20
    max_history_chars: int = 24_000
    max_output_tokens: int = 1_600


@dataclass(frozen=True)
class GenerateConversationRequest:
    contract_version: str
    conversation_id: str
    request_id: str
    message: str
    history: tuple[ContextTurn, ...] = ()
    context_metadata: dict[str, str] = field(default_factory=dict)
    context_limits: ContextLimits = field(default_factory=ContextLimits)
    preferred_provider: str | None = None
    preferred_model: str | None = None
    stream: bool = False


@dataclass(frozen=True)
class UsageMetadataSchema:
    prompt_tokens: int | None
    completion_tokens: int | None
    total_tokens: int | None
    latency_ms: int
    estimated_cost_usd: float | None = None
    tokens_reported_by_provider: bool = False


@dataclass(frozen=True)
class ProviderMetadataSchema:
    provider_id: str
    model_id: str
    finish_reason: str = "stop"


@dataclass(frozen=True)
class GenerateConversationResponse:
    contract_version: str
    conversation_id: str
    request_id: str
    owner_uid: str
    content: str
    role: str
    provider: ProviderMetadataSchema
    usage: UsageMetadataSchema

    def to_dict(self) -> dict[str, Any]:
        return {
            "contract_version": self.contract_version,
            "conversation_id": self.conversation_id,
            "request_id": self.request_id,
            "owner_uid": self.owner_uid,
            "content": self.content,
            "role": self.role,
            "provider": {
                "provider_id": self.provider.provider_id,
                "model_id": self.provider.model_id,
                "finish_reason": self.provider.finish_reason,
            },
            "usage": {
                "prompt_tokens": self.usage.prompt_tokens,
                "completion_tokens": self.usage.completion_tokens,
                "total_tokens": self.usage.total_tokens,
                "latency_ms": self.usage.latency_ms,
                "estimated_cost_usd": self.usage.estimated_cost_usd,
                "tokens_reported_by_provider": self.usage.tokens_reported_by_provider,
            },
        }

    @classmethod
    def from_dict(cls, payload: dict[str, Any]) -> "GenerateConversationResponse":
        provider_raw = payload.get("provider") if isinstance(payload.get("provider"), dict) else {}
        usage_raw = payload.get("usage") if isinstance(payload.get("usage"), dict) else {}
        return cls(
            contract_version=str(payload.get("contract_version") or "v1"),
            conversation_id=str(payload.get("conversation_id") or ""),
            request_id=str(payload.get("request_id") or ""),
            owner_uid=str(payload.get("owner_uid") or ""),
            content=str(payload.get("content") or ""),
            role=str(payload.get("role") or "assistant"),
            provider=ProviderMetadataSchema(
                provider_id=str(provider_raw.get("provider_id") or ""),
                model_id=str(provider_raw.get("model_id") or ""),
                finish_reason=str(provider_raw.get("finish_reason") or "stop"),
            ),
            usage=UsageMetadataSchema(
                prompt_tokens=usage_raw.get("prompt_tokens"),
                completion_tokens=usage_raw.get("completion_tokens"),
                total_tokens=usage_raw.get("total_tokens"),
                latency_ms=int(usage_raw.get("latency_ms") or 0),
                estimated_cost_usd=usage_raw.get("estimated_cost_usd"),
                tokens_reported_by_provider=bool(usage_raw.get("tokens_reported_by_provider", False)),
            ),
        )


@dataclass(frozen=True)
class ErrorEnvelope:
    code: str
    message: str
    request_id: str
    retryable: bool = False
    details: dict[str, Any] = field(default_factory=dict)

    def to_dict(self) -> dict[str, Any]:
        return {
            "error": {
                "code": self.code,
                "message": self.message,
                "request_id": self.request_id,
                "retryable": self.retryable,
                "details": self.details,
            }
        }


def parse_generate_request(
    payload: Any,
    settings: BackendSettings,
    authenticated_uid: str,
) -> GenerateConversationRequest:
    if not isinstance(payload, dict):
        raise BadRequestError("INVALID_REQUEST_BODY", "Request body must be a JSON object.")

    for key in payload.keys():
        if key in _FORBIDDEN_OWNER_FIELDS:
            supplied = str(payload.get(key) or "").strip()
            if supplied and supplied != authenticated_uid:
                raise ForbiddenError(
                    "UID_SPOOFING_REJECTED",
                    "Client-supplied owner identity does not match authenticated account.",
                )
            raise BadRequestError(
                "FORBIDDEN_FIELD",
                f"Identity field '{key}' is derived server-side and must not be submitted.",
            )
        if key not in _ALLOWED_REQUEST_FIELDS:
            raise BadRequestError("UNKNOWN_FIELD", f"Unsupported request field: '{key}'.")

    contract_version = str(payload.get("contract_version") or "v1").strip()
    if contract_version != "v1":
        raise BadRequestError("UNSUPPORTED_CONTRACT_VERSION", f"Unsupported contract_version '{contract_version}'.")

    conversation_id = payload.get("conversation_id")
    if not isinstance(conversation_id, str) or not _ID_PATTERN.match(conversation_id.strip()):
        raise BadRequestError(
            "INVALID_CONVERSATION_ID",
            "conversation_id must be 1-128 safe identifier characters.",
        )

    request_id = payload.get("request_id")
    if not isinstance(request_id, str) or not _ID_PATTERN.match(request_id.strip()):
        raise BadRequestError(
            "INVALID_REQUEST_ID",
            "request_id must be 1-128 safe identifier characters.",
        )

    message = payload.get("message")
    if not isinstance(message, str) or not message.strip():
        raise BadRequestError("EMPTY_MESSAGE", "message must be a non-empty string.")
    if len(message) > settings.max_message_chars:
        raise BadRequestError(
            "MESSAGE_TOO_LARGE",
            f"message exceeds limit of {settings.max_message_chars} characters.",
            {"max_message_chars": settings.max_message_chars},
        )

    raw_limits = payload.get("context_limits") or {}
    if not isinstance(raw_limits, dict):
        raise BadRequestError("INVALID_CONTEXT_LIMITS", "context_limits must be an object.")
    for k in raw_limits:
        if k not in _ALLOWED_LIMITS_FIELDS:
            raise BadRequestError("INVALID_CONTEXT_LIMITS", f"Unsupported context_limits field '{k}'.")

    max_turns = _bounded_int(
        raw_limits.get("max_history_turns"),
        default=settings.max_history_turns,
        minimum=0,
        maximum=settings.max_history_turns,
        field_name="context_limits.max_history_turns",
    )
    max_chars = _bounded_int(
        raw_limits.get("max_history_chars"),
        default=settings.max_history_total_chars,
        minimum=128,
        maximum=settings.max_history_total_chars,
        field_name="context_limits.max_history_chars",
    )
    max_output_tokens = _bounded_int(
        raw_limits.get("max_output_tokens"),
        default=1600,
        minimum=32,
        maximum=4096,
        field_name="context_limits.max_output_tokens",
    )

    raw_history = payload.get("history") or []
    if not isinstance(raw_history, list):
        raise BadRequestError("INVALID_HISTORY", "history must be an array of turns.")
    if len(raw_history) > max_turns:
        raise BadRequestError(
            "CONTEXT_LIMIT_EXCEEDED",
            f"history turn count ({len(raw_history)}) exceeds limit ({max_turns}).",
            {"max_history_turns": max_turns},
        )

    parsed_turns: list[ContextTurn] = []
    total_history_chars = 0
    for idx, turn in enumerate(raw_history):
        if not isinstance(turn, dict):
            raise BadRequestError("INVALID_HISTORY", f"history[{idx}] must be an object.")
        for k in turn:
            if k not in _ALLOWED_HISTORY_FIELDS:
                raise BadRequestError("INVALID_HISTORY", f"Unsupported field '{k}' in history[{idx}].")
        role = turn.get("role")
        if not isinstance(role, str) or role.strip().lower() not in SUPPORTED_ROLES:
            raise BadRequestError(
                "UNSUPPORTED_ROLE",
                f"history[{idx}].role must be one of {sorted(SUPPORTED_ROLES)}.",
            )
        turn_content = turn.get("content")
        if not isinstance(turn_content, str) or not turn_content.strip():
            raise BadRequestError("INVALID_HISTORY", f"history[{idx}].content must be a non-empty string.")
        if len(turn_content) > settings.max_history_turn_chars:
            raise BadRequestError(
                "CONTEXT_LIMIT_EXCEEDED",
                f"history[{idx}].content exceeds max turn length ({settings.max_history_turn_chars}).",
            )
        total_history_chars += len(turn_content)
        if total_history_chars > max_chars:
            raise BadRequestError(
                "CONTEXT_LIMIT_EXCEEDED",
                f"history total character length exceeds limit ({max_chars}).",
                {"max_history_chars": max_chars},
            )
        ts = turn.get("timestamp_ms")
        if ts is not None and (not isinstance(ts, int) or ts < 0):
            raise BadRequestError("INVALID_HISTORY", f"history[{idx}].timestamp_ms must be a non-negative integer.")
        parsed_turns.append(
            ContextTurn(
                role=role.strip().lower(),
                content=turn_content.strip(),
                timestamp_ms=ts,
            )
        )

    raw_meta = payload.get("context_metadata") or {}
    if not isinstance(raw_meta, dict):
        raise BadRequestError("INVALID_CONTEXT_METADATA", "context_metadata must be a string map.")
    if len(raw_meta) > settings.max_context_metadata_items:
        raise BadRequestError(
            "CONTEXT_LIMIT_EXCEEDED",
            f"context_metadata exceeds limit of {settings.max_context_metadata_items} entries.",
        )
    metadata: dict[str, str] = {}
    for k, v in raw_meta.items():
        if not isinstance(k, str) or not isinstance(v, str) or len(k) > 64 or len(v) > 256:
            raise BadRequestError(
                "INVALID_CONTEXT_METADATA",
                "context_metadata keys (<=64 chars) and values (<=256 chars) must be strings.",
            )
        metadata[k.strip()] = v.strip()

    pref_provider = payload.get("preferred_provider")
    if pref_provider is not None and (not isinstance(pref_provider, str) or len(pref_provider) > 64):
        raise BadRequestError("INVALID_PROVIDER", "preferred_provider must be a string <= 64 chars.")
    pref_model = payload.get("preferred_model")
    if pref_model is not None and (not isinstance(pref_model, str) or len(pref_model) > 128):
        raise BadRequestError("INVALID_MODEL", "preferred_model must be a string <= 128 chars.")

    stream_flag = payload.get("stream", False)
    if not isinstance(stream_flag, bool):
        raise BadRequestError("INVALID_STREAM_FLAG", "stream must be a boolean.")

    return GenerateConversationRequest(
        contract_version=contract_version,
        conversation_id=conversation_id.strip(),
        request_id=request_id.strip(),
        message=message.strip(),
        history=tuple(parsed_turns),
        context_metadata=metadata,
        context_limits=ContextLimits(
            max_history_turns=max_turns,
            max_history_chars=max_chars,
            max_output_tokens=max_output_tokens,
        ),
        preferred_provider=pref_provider.strip() if pref_provider else None,
        preferred_model=pref_model.strip() if pref_model else None,
        stream=stream_flag,
    )


def _bounded_int(
    value: Any,
    default: int,
    minimum: int,
    maximum: int,
    field_name: str,
) -> int:
    if value is None:
        return default
    if isinstance(value, bool) or not isinstance(value, int):
        raise BadRequestError("INVALID_CONTEXT_LIMITS", f"{field_name} must be an integer.")
    if value < minimum or value > maximum:
        raise BadRequestError(
            "CONTEXT_LIMIT_EXCEEDED",
            f"{field_name} ({value}) must be between {minimum} and {maximum}.",
        )
    return value
