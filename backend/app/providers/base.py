from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass, field
import threading
from typing import Any, Iterator

from app.schemas.contracts import ContextLimits, ContextTurn


class ProviderRuntimeState:
    NOT_CONFIGURED = "NOT_CONFIGURED"
    CONFIGURED = "CONFIGURED"
    AVAILABLE = "AVAILABLE"
    TEMPORARILY_UNAVAILABLE = "TEMPORARILY_UNAVAILABLE"
    RATE_LIMITED = "RATE_LIMITED"
    AUTHENTICATION_FAILED = "AUTHENTICATION_FAILED"


@dataclass(frozen=True)
class ProviderRuntimeStatus:
    configured: bool
    state: str
    reason: str
    last_error_code: str | None = None
    cooldown_until_ms: int | None = None


@dataclass(frozen=True)
class ProviderCapabilities:
    provider_id: str
    display_name: str
    supports_text_generation: bool = True
    supports_streaming: bool = False
    supports_tool_calling: bool = False
    supports_structured_output: bool = False
    supports_usage_reporting: bool = False
    max_context_window: int = 8_192
    default_model_id: str = ""
    supported_models: tuple[str, ...] = ()

    def to_dict(
        self,
        configured: bool,
        status: str,
        status_reason: str,
        *,
        last_error_code: str | None = None,
        cooldown_until_ms: int | None = None,
    ) -> dict[str, Any]:
        payload: dict[str, Any] = {
            "provider_id": self.provider_id,
            "display_name": self.display_name,
            "configured": configured,
            "status": status,
            "status_reason": status_reason,
            "default_model_id": self.default_model_id,
            "supported_models": list(self.supported_models),
            "capabilities": {
                "text_generation": self.supports_text_generation,
                "streaming": self.supports_streaming,
                "tool_calling": self.supports_tool_calling,
                "structured_output": self.supports_structured_output,
                "usage_reporting": self.supports_usage_reporting,
                "max_context_window": self.max_context_window,
            },
        }
        if last_error_code is not None:
            payload["last_error_code"] = last_error_code
        if cooldown_until_ms is not None:
            payload["cooldown_until_ms"] = cooldown_until_ms
        return payload


@dataclass(frozen=True)
class NormalizedProviderRequest:
    request_id: str
    conversation_id: str
    owner_uid: str
    message: str
    history: tuple[ContextTurn, ...]
    limits: ContextLimits
    model_id: str | None = None
    context_metadata: dict[str, str] = field(default_factory=dict)
    assembled_prompt: Any | None = None
    cancel_event: threading.Event | None = field(default=None, compare=False, repr=False)


@dataclass(frozen=True)
class NormalizedProviderUsage:
    prompt_tokens: int | None = None
    completion_tokens: int | None = None
    total_tokens: int | None = None
    tokens_reported_by_provider: bool = False


@dataclass(frozen=True)
class NormalizedProviderResponse:
    content: str
    provider_id: str
    model_id: str
    finish_reason: str = "stop"
    usage: NormalizedProviderUsage = field(default_factory=NormalizedProviderUsage)
    latency_ms: int | None = None
    provider_request_id: str | None = None


@dataclass(frozen=True)
class NormalizedStreamChunk:
    delta_text: str
    model_id: str
    is_final: bool = False
    finish_reason: str | None = None
    usage: NormalizedProviderUsage | None = None


class ProviderAdapterError(Exception):
    """Normalized exception emitted by any provider adapter."""

    def __init__(
        self,
        code: str,
        safe_message: str,
        http_status: int = 502,
        retryable: bool = False,
        category: str = "provider_error",
        headers: dict[str, str] | None = None,
    ) -> None:
        super().__init__(safe_message)
        self.code = code
        self.safe_message = safe_message
        self.http_status = http_status
        self.retryable = retryable
        self.category = category
        self.headers = dict(headers or {})


class AiProviderAdapter(ABC):
    handles_own_retries: bool = False

    @property
    @abstractmethod
    def capabilities(self) -> ProviderCapabilities:
        ...

    @abstractmethod
    def is_configured(self) -> tuple[bool, str]:
        ...

    def runtime_status(self) -> ProviderRuntimeStatus:
        configured, reason = self.is_configured()
        return ProviderRuntimeStatus(
            configured=configured,
            state=ProviderRuntimeState.CONFIGURED if configured else ProviderRuntimeState.NOT_CONFIGURED,
            reason=reason,
        )

    @abstractmethod
    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        ...

    def stream(self, request: NormalizedProviderRequest) -> Iterator[NormalizedStreamChunk]:
        response = self.generate(request)
        yield NormalizedStreamChunk(
            delta_text=response.content,
            model_id=response.model_id,
            is_final=True,
            finish_reason=response.finish_reason,
            usage=response.usage,
        )
