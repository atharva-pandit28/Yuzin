from __future__ import annotations

import threading
import time
from typing import Any

from app.core.config import BackendSettings
from app.providers.base import ProviderRuntimeState
from app.providers.registry import ProviderCapabilityRegistry
from app.teacher_council.adapters import (
    ClaudeTeacherAdapter,
    ExistingRegistryTeacherAdapter,
    OpenAITeacherAdapter,
    TeacherProviderAdapter,
)
from app.teacher_council.models import TeacherCapabilitySpec


class TeacherCapabilityRegistry:
    """Tracks Teacher Council specializations, supported languages, safety review capability, and pricing estimates."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._specs: dict[str, TeacherCapabilitySpec] = {}

    def register(self, spec: TeacherCapabilitySpec) -> None:
        with self._lock:
            self._specs[spec.teacher_id] = spec

    def get(self, teacher_id: str) -> TeacherCapabilitySpec | None:
        with self._lock:
            return self._specs.get(teacher_id)

    def list_specs(self) -> list[TeacherCapabilitySpec]:
        with self._lock:
            return [self._specs[k] for k in sorted(self._specs.keys())]

    def recommend_for_category(self, category: str) -> list[str]:
        cat = (category or "").strip().lower()
        with self._lock:
            matched = [
                tid
                for tid, spec in sorted(self._specs.items())
                if cat in spec.specializations or cat in spec.supported_languages
            ]
            return matched or sorted(self._specs.keys())


class TeacherRegistry:
    """
    Centralized Teacher Registry integrated cleanly with Phase 36 ProviderCapabilityRegistry.
    Never modifies active Android Gemini chat lock (`allow_automatic_switching = False`).
    Never runs billable network probes in status checks.
    """

    def __init__(
        self,
        *,
        provider_registry: ProviderCapabilityRegistry,
        capability_registry: TeacherCapabilityRegistry | None = None,
    ) -> None:
        self._lock = threading.Lock()
        self._provider_registry = provider_registry
        self._capability_registry = capability_registry or TeacherCapabilityRegistry()
        self._teachers: dict[str, TeacherProviderAdapter] = {}
        self._telemetry: dict[str, dict[str, Any]] = {}

    @property
    def capability_registry(self) -> TeacherCapabilityRegistry:
        return self._capability_registry

    @property
    def provider_registry(self) -> ProviderCapabilityRegistry:
        return self._provider_registry

    def register_teacher(
        self,
        adapter: TeacherProviderAdapter,
        *,
        sync_to_provider_registry: bool = True,
    ) -> None:
        with self._lock:
            self._teachers[adapter.teacher_id] = adapter
            self._capability_registry.register(adapter.capability_spec)
            self._telemetry.setdefault(
                adapter.teacher_id,
                {
                    "requests": 0,
                    "successes": 0,
                    "failures": 0,
                    "total_tokens": 0,
                    "estimated_spend_usd": 0.0,
                    "last_latency_ms": None,
                    "last_error_code": None,
                    "last_updated_ms": None,
                },
            )
        if sync_to_provider_registry:
            ready, _ = adapter.is_configured()
            pid = adapter.provider_id.strip().lower()
            existing = self._provider_registry._adapters.get(pid)
            if ready and existing is None and pid != "gemini":
                self._provider_registry.register_adapter(
                    adapter.as_ai_provider_adapter(),
                    make_default=False,
                )

    def get(self, teacher_id: str) -> TeacherProviderAdapter | None:
        with self._lock:
            return self._teachers.get(teacher_id.strip())

    def record_outcome(
        self,
        *,
        teacher_id: str,
        success: bool,
        latency_ms: int,
        total_tokens: int,
        estimated_cost_usd: float,
        error_code: str | None = None,
    ) -> None:
        with self._lock:
            stats = self._telemetry.setdefault(
                teacher_id,
                {
                    "requests": 0,
                    "successes": 0,
                    "failures": 0,
                    "total_tokens": 0,
                    "estimated_spend_usd": 0.0,
                    "last_latency_ms": None,
                    "last_error_code": None,
                    "last_updated_ms": None,
                },
            )
            stats["requests"] += 1
            if success:
                stats["successes"] += 1
                stats["last_error_code"] = None
                stats["last_latency_ms"] = latency_ms
                stats["total_tokens"] += max(0, total_tokens)
                stats["estimated_spend_usd"] = round(
                    stats["estimated_spend_usd"] + max(0.0, estimated_cost_usd), 6
                )
            else:
                stats["failures"] += 1
                if error_code:
                    stats["last_error_code"] = error_code
            stats["last_updated_ms"] = int(time.time() * 1000)

    def list_statuses(self) -> list[dict[str, Any]]:
        with self._lock:
            items = sorted(self._teachers.items(), key=lambda kv: kv[0])
            telemetry_copy = {k: dict(v) for k, v in self._telemetry.items()}

        statuses: list[dict[str, Any]] = []
        for tid, adapter in items:
            rt = adapter.runtime_status()
            spec = adapter.capability_spec
            statuses.append(
                {
                    "teacher_id": tid,
                    "provider_id": spec.provider_id,
                    "display_name": spec.display_name,
                    "configured": rt.configured,
                    "status": rt.state,
                    "status_reason": rt.reason,
                    "auth_status": rt.auth_status,
                    "rate_limit_status": rt.rate_limit_status,
                    "last_error_code": rt.last_error_code,
                    "requires_separate_api_credits": spec.requires_separate_api_credits,
                    "subscription_disclaimer": spec.subscription_disclaimer,
                    "capabilities": spec.to_dict(),
                    "telemetry": telemetry_copy.get(tid, {}),
                }
            )
        return statuses

    def configured_teacher_ids(self) -> list[str]:
        with self._lock:
            items = list(self._teachers.items())
        return [tid for tid, adp in items if adp.is_configured()[0]]

    def summary(self) -> dict[str, Any]:
        statuses = self.list_statuses()
        available_count = sum(
            1
            for s in statuses
            if s["configured"] and s["status"] == ProviderRuntimeState.AVAILABLE
        )
        return {
            "total_teachers": len(statuses),
            "configured_teachers": sum(1 for s in statuses if s["configured"]),
            "available_teachers": available_count,
            "production_chat_provider": "gemini",
            "auto_switching_enabled": False,
            "teachers": statuses,
        }


def build_default_teacher_registry(
    settings: BackendSettings,
    provider_registry: ProviderCapabilityRegistry,
) -> TeacherRegistry:
    reg = TeacherRegistry(provider_registry=provider_registry)
    reg.register_teacher(OpenAITeacherAdapter(settings), sync_to_provider_registry=True)
    reg.register_teacher(ClaudeTeacherAdapter(settings), sync_to_provider_registry=True)
    groq_adapter = provider_registry._adapters.get("groq")
    if groq_adapter is not None:
        reg.register_teacher(
            ExistingRegistryTeacherAdapter(groq_adapter, teacher_id="groq_teacher"),
            sync_to_provider_registry=False,
        )
    return reg
