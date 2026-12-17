from __future__ import annotations

from dataclasses import dataclass
import threading
import time
from typing import Any

from app.core.config import BackendSettings
from app.core.errors import BadRequestError, ServiceUnavailableError
from app.providers.base import (
    AiProviderAdapter,
    FutureProviderSlotAdapter,
    LocalModelProviderInterface,
    ProviderCapabilities,
    ProviderDeploymentRole,
    ProviderRuntimeState,
)
from app.providers.capabilities import ModelCapabilityRegistry
from app.providers.groq_adapter import GroqProviderAdapter


@dataclass(frozen=True)
class UnconfiguredProviderDescriptor:
    capabilities: ProviderCapabilities
    reason: str


@dataclass
class ProviderTelemetryStats:
    total_requests: int = 0
    successful_requests: int = 0
    failed_requests: int = 0
    total_tokens: int = 0
    cumulative_latency_ms: int = 0
    last_latency_ms: int | None = None
    last_error_code: str | None = None
    last_updated_ms: int | None = None

    def average_latency_ms(self) -> float | None:
        if self.successful_requests <= 0 or self.cumulative_latency_ms <= 0:
            return None
        return round(self.cumulative_latency_ms / self.successful_requests, 2)

    def to_dict(self) -> dict[str, Any]:
        return {
            "total_requests": self.total_requests,
            "successful_requests": self.successful_requests,
            "failed_requests": self.failed_requests,
            "total_tokens": self.total_tokens,
            "average_latency_ms": self.average_latency_ms(),
            "last_latency_ms": self.last_latency_ms,
            "last_error_code": self.last_error_code,
            "last_updated_ms": self.last_updated_ms,
        }


def _planned_future_descriptors() -> tuple[UnconfiguredProviderDescriptor, ...]:
    return (
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
                provider_id="gemini",
                display_name="Gemini (Firebase AI Logic Production Route)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=True,
                supports_structured_output=True,
                supports_usage_reporting=True,
                max_context_window=1_000_000,
                default_model_id="gemini-3.8-flash",
                supported_models=("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-4-argon"),
                deployment_role=ProviderDeploymentRole.PRODUCTION,
                supports_long_context=True,
            ),
            reason="Active Gemini production traffic executes on Android via Firebase AI Logic; backend server execution is unconfigured.",
        ),
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
                provider_id="openai",
                display_name="OpenAI Server Adapter (Future Slot)",
                supports_text_generation=True,
                supports_streaming=True,
                supports_tool_calling=True,
                supports_structured_output=True,
                supports_usage_reporting=True,
                max_context_window=128_000,
                default_model_id="unconfigured",
                supported_models=(),
                deployment_role=ProviderDeploymentRole.FUTURE_SLOT,
                supports_long_context=True,
            ),
            reason="Reserved future server-side provider slot; no adapter integrated or API key configured.",
        ),
        UnconfiguredProviderDescriptor(
            capabilities=ProviderCapabilities(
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
            reason="Future local inference interface; no local engine is installed or running.",
        ),
    )


class ProviderCapabilityRegistry:
    """
    Central registry for AI provider adapters, model capability declarations, and future slots.
    Readiness checks NEVER execute billable external API probe calls.
    """

    def __init__(self, model_registry: ModelCapabilityRegistry | None = None) -> None:
        self._adapters: dict[str, AiProviderAdapter] = {}
        self._declared_unconfigured: dict[str, UnconfiguredProviderDescriptor] = {}
        self._planned_slots: dict[str, UnconfiguredProviderDescriptor] = {
            desc.capabilities.provider_id: desc for desc in _planned_future_descriptors()
        }
        self._default_provider_id: str | None = None
        self._model_registry = model_registry or ModelCapabilityRegistry()
        self._telemetry_lock = threading.Lock()
        self._telemetry: dict[str, ProviderTelemetryStats] = {}

    @property
    def model_registry(self) -> ModelCapabilityRegistry:
        return self._model_registry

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

    def record_provider_outcome(
        self,
        *,
        provider_id: str,
        success: bool,
        latency_ms: int | None = None,
        total_tokens: int | None = None,
        error_code: str | None = None,
    ) -> None:
        pid = (provider_id or "").strip().lower()
        if not pid:
            return
        with self._telemetry_lock:
            stats = self._telemetry.setdefault(pid, ProviderTelemetryStats())
            stats.total_requests += 1
            if success:
                stats.successful_requests += 1
                stats.last_error_code = None
                if latency_ms is not None and latency_ms >= 0:
                    stats.cumulative_latency_ms += latency_ms
                    stats.last_latency_ms = latency_ms
                if total_tokens is not None and total_tokens > 0:
                    stats.total_tokens += total_tokens
            else:
                stats.failed_requests += 1
                stats.last_error_code = error_code or stats.last_error_code
            stats.last_updated_ms = int(time.time() * 1000)

    def get_provider_telemetry(self, provider_id: str) -> dict[str, Any]:
        pid = (provider_id or "").strip().lower()
        with self._telemetry_lock:
            stats = self._telemetry.get(pid)
            return stats.to_dict() if stats is not None else ProviderTelemetryStats().to_dict()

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
        for pid, adapter in sorted(self._adapters.items()):
            rt = adapter.runtime_status()
            items.append(
                adapter.capabilities.to_dict(
                    rt.configured,
                    rt.state,
                    rt.reason,
                    last_error_code=rt.last_error_code,
                    cooldown_until_ms=rt.cooldown_until_ms,
                    auth_status=rt.auth_status,
                    rate_limit_status=rt.rate_limit_status,
                    usage_summary=self.get_provider_telemetry(pid),
                )
            )
        for pid, desc in sorted(self._declared_unconfigured.items()):
            items.append(
                desc.capabilities.to_dict(
                    False,
                    ProviderRuntimeState.NOT_CONFIGURED,
                    desc.reason,
                    auth_status="not_configured",
                    rate_limit_status="unavailable",
                    usage_summary=self.get_provider_telemetry(pid),
                )
            )
        return items

    def list_planned_provider_slots(self) -> list[dict[str, Any]]:
        return [
            desc.capabilities.to_dict(
                False,
                ProviderRuntimeState.NOT_CONFIGURED,
                desc.reason,
                auth_status="not_configured",
                rate_limit_status="unavailable",
            )
            for _pid, desc in sorted(self._planned_slots.items())
        ]

    def build_unified_inventory(self) -> dict[str, Any]:
        """Full Phase 36 unified orchestration view including registered, planned, and model capabilities."""
        registered = self.list_provider_statuses()
        planned = self.list_planned_provider_slots()
        seen_pids = {item["provider_id"] for item in registered}
        all_providers = list(registered) + [p for p in planned if p["provider_id"] not in seen_pids]
        return {
            "contract_version": "v1",
            "active_android_production_provider": "gemini",
            "active_android_production_route": "firebase_ai_logic",
            "auto_switching_enabled": False,
            "providers": all_providers,
            "models": [m.to_dict() for m in self._model_registry.list_models()],
        }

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
    Registers the real GroqProviderAdapter (server-side staging) and declares planned
    slots (gemini, openai, local). When `include_future_slots=True`, also registers
    explicit FutureProviderSlotAdapter (openai) and LocalModelProviderInterface (local)
    contracts cleanly without inventing availability.
    """
    cfg = settings or BackendSettings()
    registry = ProviderCapabilityRegistry()
    registry.register_adapter(GroqProviderAdapter(cfg))

    for desc in _planned_future_descriptors():
        pid = desc.capabilities.provider_id
        if pid == "gemini":
            registry.declare_unconfigured(desc.capabilities, desc.reason)
        elif include_future_slots:
            if pid == "local":
                registry.register_adapter(LocalModelProviderInterface())
            else:
                registry.register_adapter(FutureProviderSlotAdapter(desc.capabilities, desc.reason))
    return registry
