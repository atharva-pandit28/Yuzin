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
    UNSUPPORTED = "UNSUPPORTED"


ALL_PROVIDER_RUNTIME_STATES: tuple[str, ...] = (
    ProviderRuntimeState.NOT_CONFIGURED,
    ProviderRuntimeState.CONFIGURED,
    ProviderRuntimeState.AVAILABLE,
    ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
    ProviderRuntimeState.RATE_LIMITED,
    ProviderRuntimeState.AUTHENTICATION_FAILED,
    ProviderRuntimeState.UNSUPPORTED,
)


class ProviderDeploymentRole:
    PRODUCTION = "PRODUCTION"
    STAGING = "STAGING"
    TEST = "TEST"
    FUTURE_SLOT = "FUTURE_SLOT"


class AiTaskType:
    GENERAL_CONVERSATION = "general_conversation"
    COMPLEX_REASONING = "complex_reasoning"
    CODING = "coding"
    RESEARCH = "research"
    STRUCTURED_PLANNING = "structured_planning"
    KNOWLEDGE_MEMORY = "knowledge_memory"
    FALLBACK = "fallback"


class ModelCapabilityTag:
    GENERAL_CONVERSATION = "general_conversation"
    COMPLEX_REASONING = "complex_reasoning"
    CODING = "coding"
    STRUCTURED_OUTPUT = "structured_output"
    TOOL_PLANNING = "tool_planning"
    STREAMING = "streaming"
    LONG_CONTEXT = "long_context"
    RESEARCH_ASSISTANCE = "research_assistance"
    UNKNOWN = "unknown"


@dataclass(frozen=True)
class ProviderRuntimeStatus:
    configured: bool
    state: str
    reason: str
    last_error_code: str | None = None
    cooldown_until_ms: int | None = None
    auth_status: str = "unconfigured"
    rate_limit_status: str = "normal"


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
    deployment_role: str = ProviderDeploymentRole.STAGING
    supports_long_context: bool = False

    def to_dict(
        self,
        configured: bool,
        status: str,
        status_reason: str,
        *,
        last_error_code: str | None = None,
        cooldown_until_ms: int | None = None,
        auth_status: str | None = None,
        rate_limit_status: str | None = None,
        usage_summary: dict[str, Any] | None = None,
    ) -> dict[str, Any]:
        payload: dict[str, Any] = {
            "provider_id": self.provider_id,
            "display_name": self.display_name,
            "configured": configured,
            "status": status,
            "status_reason": status_reason,
            "default_model_id": self.default_model_id,
            "supported_models": list(self.supported_models),
            "deployment_role": self.deployment_role,
            "capabilities": {
                "text_generation": self.supports_text_generation,
                "streaming": self.supports_streaming,
                "tool_calling": self.supports_tool_calling,
                "structured_output": self.supports_structured_output,
                "usage_reporting": self.supports_usage_reporting,
                "long_context": self.supports_long_context or self.max_context_window >= 64_000,
                "max_context_window": self.max_context_window,
            },
        }
        if last_error_code is not None:
            payload["last_error_code"] = last_error_code
        if cooldown_until_ms is not None:
            payload["cooldown_until_ms"] = cooldown_until_ms
        if auth_status is not None:
            payload["auth_status"] = auth_status
        if rate_limit_status is not None:
            payload["rate_limit_status"] = rate_limit_status
        if usage_summary is not None:
            payload["usage_metadata"] = usage_summary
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
    # Phase 36 unified provider-independent fields (backwards-compatible defaults)
    system_instructions: str = ""
    memory_context: tuple[str, ...] = ()
    knowledge_context: tuple[str, ...] = ()
    structured_output_schema: dict[str, Any] | None = None
    tool_planning_required: bool = False
    stream_preferred: bool = False
    deadline_epoch_ms: int | None = None
    max_output_tokens: int | None = None
    task_type: str = AiTaskType.GENERAL_CONVERSATION


@dataclass(frozen=True)
class NormalizedProviderUsage:
    prompt_tokens: int | None = None
    completion_tokens: int | None = None
    total_tokens: int | None = None
    tokens_reported_by_provider: bool = False
    estimated_cost_usd: float | None = None


@dataclass(frozen=True)
class NormalizedProviderResponse:
    content: str
    provider_id: str
    model_id: str
    finish_reason: str = "stop"
    usage: NormalizedProviderUsage = field(default_factory=NormalizedProviderUsage)
    latency_ms: int | None = None
    provider_request_id: str | None = None
    # Phase 36 unified response fields
    structured_output: dict[str, Any] | None = None
    completion_status: str = "COMPLETED"
    error_category: str | None = None
    timestamp_ms: int | None = None


@dataclass(frozen=True)
class NormalizedStreamChunk:
    delta_text: str
    model_id: str
    is_final: bool = False
    finish_reason: str | None = None
    usage: NormalizedProviderUsage | None = None
    provider_id: str | None = None
    error_code: str | None = None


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
            auth_status="configured" if configured else "not_configured",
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
            provider_id=response.provider_id,
        )


class FutureProviderSlotAdapter(AiProviderAdapter):
    """
    Truthful adapter contract for unimplemented or reserved future providers (e.g., OpenAI slot).
    Never invents credentials, never fabricates availability, and always raises clean
    PROVIDER_NOT_CONFIGURED errors if invoked.
    """

    def __init__(self, caps: ProviderCapabilities, slot_reason: str) -> None:
        self._caps = caps
        self._slot_reason = slot_reason

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def is_configured(self) -> tuple[bool, str]:
        return False, self._slot_reason

    def runtime_status(self) -> ProviderRuntimeStatus:
        return ProviderRuntimeStatus(
            configured=False,
            state=ProviderRuntimeState.NOT_CONFIGURED,
            reason=self._slot_reason,
            auth_status="not_configured",
            rate_limit_status="unavailable",
        )

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        raise ProviderAdapterError(
            code="PROVIDER_NOT_CONFIGURED",
            safe_message=f"Provider '{self._caps.provider_id}' is not implemented or configured: {self._slot_reason}",
            http_status=503,
            retryable=False,
            category="not_configured",
        )


class LocalModelProviderInterface(FutureProviderSlotAdapter):
    """
    Future-compatible local inference contract for on-device or local-server LLMs.
    Truthfully reports unconfigured / unavailable unless a verified local runtime is attached.
    """

    def __init__(self, runtime_attached: bool = False, reason: str | None = None) -> None:
        msg = reason or "No local inference runtime is installed or running in this build."
        super().__init__(
            caps=ProviderCapabilities(
                provider_id="local",
                display_name="Local Model Provider (Future Interface)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=False,
                supports_structured_output=True,
                supports_usage_reporting=False,
                max_context_window=32_768,
                default_model_id="unconfigured",
                supported_models=(),
                deployment_role=ProviderDeploymentRole.FUTURE_SLOT,
                supports_long_context=False,
            ),
            slot_reason=msg,
        )
        self._runtime_attached = runtime_attached

    def is_configured(self) -> tuple[bool, str]:
        if not self._runtime_attached:
            return False, self._slot_reason
        return True, "local_runtime_attached"
