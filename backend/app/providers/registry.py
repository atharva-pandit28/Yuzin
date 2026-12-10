from __future__ import annotations

from dataclasses import dataclass
from typing import Any

from app.core.config import BackendSettings
from app.core.errors import BadRequestError, ServiceUnavailableError
from app.providers.base import (
    AiProviderAdapter,
    ProviderCapabilities,
    ProviderRuntimeState,
)
from app.providers.groq_adapter import GroqProviderAdapter


@dataclass(frozen=True)
class UnconfiguredProviderDescriptor:
    capabilities: ProviderCapabilities
    reason: str


def _planned_future_descriptors() -> tuple[UnconfiguredProviderDescriptor, ...]:
    return (
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
                provider_id="gemini",
                display_name="Gemini Server Adapter (Planned)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=True,
                supports_structured_output=True,
                supports_usage_reporting=True,
                max_context_window=1_000_000,
                default_model_id="unconfigured",
                supported_models=(),
            ),
            reason="Android active Gemini traffic continues directly via Firebase AI Logic in Phase 30.",
        ),
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
                provider_id="openai",
                display_name="OpenAI Server Adapter (Planned)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=True,
                supports_structured_output=True,
                supports_usage_reporting=True,
                max_context_window=128_000,
                default_model_id="unconfigured",
                supported_models=(),
            ),
            reason="Reserved future server-side provider slot; no adapter integrated yet.",
        ),
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
                provider_id="local",
                display_name="Local Inference Adapter (Planned)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=False,
                supports_structured_output=True,
                supports_usage_reporting=False,
                max_context_window=32_768,
                default_model_id="unconfigured",
                supported_models=(),
            ),
            reason="Reserved future self-hosted/local inference provider slot; no adapter integrated yet.",
        ),
    )


class ProviderCapabilityRegistry:
    """
    Central registry for AI provider adapters and future provider declarations.
    Readiness checks NEVER execute billable external API probe calls.
    """

    def __init__(self) -> None:
        self._adapters: dict[str, AiProviderAdapter] = {}
        self._declared_unconfigured: dict[str, UnconfiguredProviderDescriptor] = {}
        self._planned_slots: dict[str, UnconfiguredProviderDescriptor] = {
            desc.capabilities.provider_id: desc for desc in _planned_future_descriptors()
        }
        self._default_provider_id: str | None = None

    def register_adapter(self, adapter: AiProviderAdapter, make_default: bool = False) -> None:
        pid = adapter.capabilities.provider_id.strip().lower()
        self._adapters[pid] = adapter
        self._declared_unconfigured.pop(pid, None)
        self._planned_slots.pop(pid, None)
        ready, _ = adapter.is_configured()
        if make_default or (self._default_provider_id is None and ready):
            self._default_provider_id = pid

    def declare_unconfigured(self, capabilities: ProviderCapabilities, reason: str) -> None:
        pid = capabilities.provider_id.strip().lower()
        if pid not in self._adapters:
            desc = UnconfiguredProviderDescriptor(
                capabilities=capabilities,
                reason=reason,
            )
            self._declared_unconfigured[pid] = desc
            self._planned_slots[pid] = desc

    def resolve_for_request(self, preferred_provider: str | None = None) -> AiProviderAdapter:
        if preferred_provider:
            pid = preferred_provider.strip().lower()
            if pid in self._adapters:
                adapter = self._adapters[pid]
                ready, reason = adapter.is_configured()
                if not ready:
                    raise ServiceUnavailableError(
                        "PROVIDER_NOT_CONFIGURED",
                        f"Requested provider '{pid}' is not configured: {reason}",
                        retryable=False,
                    )
                return adapter
            if pid in self._declared_unconfigured or pid in self._planned_slots:
                desc = self._declared_unconfigured.get(pid) or self._planned_slots[pid]
                raise ServiceUnavailableError(
                    "PROVIDER_NOT_CONFIGURED",
                    f"Provider '{pid}' is not configured in this environment: {desc.reason}",
                    retryable=False,
                )
            raise BadRequestError("UNKNOWN_PROVIDER", f"Unknown AI provider '{pid}'.")

        if self._default_provider_id and self._default_provider_id in self._adapters:
            adapter = self._adapters[self._default_provider_id]
            ready, reason = adapter.is_configured()
            if ready:
                return adapter
            raise ServiceUnavailableError(
                "PROVIDER_NOT_CONFIGURED",
                f"Default provider '{self._default_provider_id}' is not configured: {reason}",
                retryable=False,
            )

        for adapter in self._adapters.values():
            ready, _ = adapter.is_configured()
            if ready:
                return adapter

        raise ServiceUnavailableError(
            "NO_ACTIVE_PROVIDER",
            "No backend AI provider adapter is configured in this environment.",
            retryable=False,
        )

    def list_provider_statuses(self) -> list[dict[str, Any]]:
        items: list[dict[str, Any]] = []
        for _pid, adapter in sorted(self._adapters.items()):
            rt = adapter.runtime_status()
            items.append(
                adapter.capabilities.to_dict(
                    rt.configured,
                    rt.state,
                    rt.reason,
                    last_error_code=rt.last_error_code,
                    cooldown_until_ms=rt.cooldown_until_ms,
                )
            )
        for _pid, desc in sorted(self._declared_unconfigured.items()):
            items.append(
                desc.capabilities.to_dict(
                    False,
                    ProviderRuntimeState.NOT_CONFIGURED,
                    desc.reason,
                )
            )
        return items

    def list_planned_provider_slots(self) -> list[dict[str, Any]]:
        return [
            desc.capabilities.to_dict(
                False,
                ProviderRuntimeState.NOT_CONFIGURED,
                desc.reason,
            )
            for _pid, desc in sorted(self._planned_slots.items())
        ]

    def summary_readiness(self) -> tuple[bool, int, int]:
        configured_count = 0
        declared_count = len(self._declared_unconfigured)
        for adapter in self._adapters.values():
            declared_count += 1
            ready, _ = adapter.is_configured()
            if ready:
                configured_count += 1
        return configured_count > 0, configured_count, declared_count

    def close(self) -> None:
        for adapter in self._adapters.values():
            close_fn = getattr(adapter, "close", None)
            if callable(close_fn):
                close_fn()


def build_default_provider_registry(
    settings: BackendSettings | None = None,
    *,
    include_future_slots: bool = False,
) -> ProviderCapabilityRegistry:
    """
    Registers the real GroqProviderAdapter (which truthfully reports NOT_CONFIGURED
    when GROQ_API_KEY is unset and CONFIGURED/AVAILABLE/etc. when configured) and
    reserves declared future slots (gemini, openai, local) without fake adapters.
    """
    cfg = settings or BackendSettings()
    registry = ProviderCapabilityRegistry()
    registry.register_adapter(GroqProviderAdapter(cfg))

    for desc in _planned_future_descriptors():
        pid = desc.capabilities.provider_id
        if pid == "gemini" or include_future_slots:
            registry.declare_unconfigured(desc.capabilities, desc.reason)
    return registry
