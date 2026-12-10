from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Callable

from app.core.config import BackendSettings
from app.storage.interfaces import QuotaReservationOutcome, UsageQuotaStore
from app.storage.memory_store import InMemoryUsageQuotaStore


@dataclass(frozen=True)
class ModelPricingRate:
    """Explicit opt-in pricing metadata per 1M tokens. Never fabricated."""

    input_usd_per_1m: float
    output_usd_per_1m: float


class UsageAndQuotaController:
    """
    Delegates daily/monthly quota enforcement and duplicate-request idempotency
    to a pluggable transactional `UsageQuotaStore`.
    Never fabricates token counts or cost estimates.
    """

    def __init__(
        self,
        settings: BackendSettings,
        pricing_rates: dict[tuple[str, str], ModelPricingRate] | None = None,
        now_fn: Callable[[], datetime] | None = None,
        store: UsageQuotaStore | None = None,
    ) -> None:
        self._settings = settings
        self._pricing = dict(pricing_rates or {})
        self._now = now_fn or (lambda: datetime.now(timezone.utc))
        self._store: UsageQuotaStore = store or InMemoryUsageQuotaStore()

    def is_ready(self) -> tuple[bool, str]:
        return self._store.is_ready()

    def _limits_dict(self) -> dict[str, int]:
        return {
            "daily_request_limit": self._settings.daily_user_request_limit,
            "monthly_request_limit": self._settings.monthly_user_request_limit,
            "daily_token_limit": self._settings.daily_user_token_limit,
            "monthly_token_limit": self._settings.monthly_user_token_limit,
        }

    def begin_or_replay(
        self,
        uid: str,
        request_id: str,
        allow_idempotent_replay: bool = True,
    ) -> QuotaReservationOutcome:
        return self._store.begin_or_replay(
            uid=uid,
            request_id=request_id,
            daily_request_limit=self._settings.daily_user_request_limit,
            monthly_request_limit=self._settings.monthly_user_request_limit,
            daily_token_limit=self._settings.daily_user_token_limit,
            monthly_token_limit=self._settings.monthly_user_token_limit,
            now_utc=self._now(),
            allow_idempotent_replay=allow_idempotent_replay,
        )

    def estimate_cost(
        self,
        provider_id: str,
        model_id: str,
        prompt_tokens: int | None,
        completion_tokens: int | None,
    ) -> float | None:
        rate = self._pricing.get((provider_id.lower(), model_id))
        if rate is None or prompt_tokens is None or completion_tokens is None:
            return None
        cost = (prompt_tokens / 1_000_000.0) * rate.input_usd_per_1m + (
            completion_tokens / 1_000_000.0
        ) * rate.output_usd_per_1m
        return round(cost, 8)

    def commit_success(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        model_id: str,
        prompt_tokens: int | None,
        completion_tokens: int | None,
        total_tokens: int | None,
        latency_ms: int,
        tokens_reported_by_provider: bool,
        response_payload: dict[str, Any] | None,
    ) -> float | None:
        cost = self.estimate_cost(provider_id, model_id, prompt_tokens, completion_tokens)
        self._store.commit_success(
            uid=uid,
            request_id=request_id,
            provider_id=provider_id,
            model_id=model_id,
            prompt_tokens=prompt_tokens,
            completion_tokens=completion_tokens,
            total_tokens=total_tokens,
            latency_ms=latency_ms,
            estimated_cost_usd=cost,
            tokens_reported_by_provider=tokens_reported_by_provider,
            response_payload=response_payload,
            now_utc=self._now(),
        )
        return cost

    def record_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
        latency_ms: int,
    ) -> None:
        self._store.record_failure(
            uid=uid,
            request_id=request_id,
            provider_id=provider_id,
            failure_category=failure_category,
            latency_ms=latency_ms,
            now_utc=self._now(),
        )

    def get_user_summary(self, uid: str) -> dict[str, Any]:
        return self._store.get_summary(
            uid=uid,
            limits=self._limits_dict(),
            now_utc=self._now(),
        )

    def delete_user_usage(self, uid: str) -> int:
        return self._store.delete_user_usage(uid)
