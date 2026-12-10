from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime
from typing import Any, Protocol


@dataclass(frozen=True)
class StorageCapability:
    mode: str  # "memory" | "sqlite_local" | "firestore"
    persistent_across_restarts: bool
    distributed_across_instances: bool
    is_production_approved: bool
    detail: str = ""

    def to_dict(self, ready: bool, detail_override: str | None = None) -> dict[str, Any]:
        return {
            "mode": self.mode,
            "ready": ready,
            "persistent_across_restarts": self.persistent_across_restarts,
            "distributed_across_instances": self.distributed_across_instances,
            "production_approved": self.is_production_approved,
            "detail": detail_override if detail_override is not None else self.detail,
        }


@dataclass(frozen=True)
class RateLimitCheckOutcome:
    allowed: bool
    current_count: float
    limit: int
    retry_after_seconds: int = 0


@dataclass(frozen=True)
class QuotaReservationOutcome:
    reservation_id: str
    is_duplicate_completed: bool = False
    cached_response: dict[str, Any] | None = None
    date_key: str = ""
    month_key: str = ""


class RateLimitStore(Protocol):
    def is_ready(self) -> tuple[bool, str]:
        ...

    def check_and_increment(
        self,
        scope: str,
        key: str,
        limit: int,
        window_seconds: int,
        now_seconds: float,
    ) -> RateLimitCheckOutcome:
        ...


class UsageQuotaStore(Protocol):
    def is_ready(self) -> tuple[bool, str]:
        ...

    def begin_or_replay(
        self,
        uid: str,
        request_id: str,
        daily_request_limit: int,
        monthly_request_limit: int,
        daily_token_limit: int,
        monthly_token_limit: int,
        now_utc: datetime,
        allow_idempotent_replay: bool = True,
    ) -> QuotaReservationOutcome:
        ...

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
        estimated_cost_usd: float | None,
        tokens_reported_by_provider: bool,
        response_payload: dict[str, Any] | None,
        now_utc: datetime,
    ) -> None:
        ...

    def record_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
        latency_ms: int,
        now_utc: datetime,
    ) -> None:
        ...

    def get_summary(
        self,
        uid: str,
        limits: dict[str, int],
        now_utc: datetime,
    ) -> dict[str, Any]:
        ...

    def delete_user_usage(self, uid: str) -> int:
        ...


class OwnershipStore(Protocol):
    def is_ready(self) -> tuple[bool, str]:
        ...

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        ...

    def get_owner(self, conversation_id: str) -> str | None:
        ...

    def delete_owner_records(self, authenticated_uid: str) -> int:
        ...


@dataclass
class SecurityStorageBundle:
    rate_limit_store: RateLimitStore
    usage_quota_store: UsageQuotaStore
    ownership_store: OwnershipStore
    capability: StorageCapability
    eval_history_store: Any = None
    eval_policy_store: Any = None
    knowledge_store: Any = None
    memory_store: Any = None

    def is_ready(self) -> tuple[bool, dict[str, Any]]:
        rl_ok, rl_msg = self.rate_limit_store.is_ready()
        q_ok, q_msg = self.usage_quota_store.is_ready()
        own_ok, own_msg = self.ownership_store.is_ready()
        all_ok = rl_ok and q_ok and own_ok
        detail = "all_stores_ready" if all_ok else "; ".join(
            msg for ok, msg in ((rl_ok, rl_msg), (q_ok, q_msg), (own_ok, own_msg)) if not ok
        )
        return all_ok, self.capability.to_dict(ready=all_ok, detail_override=detail)

    def close(self) -> None:
        for component in (self.rate_limit_store, self.usage_quota_store, self.ownership_store):
            close_fn = getattr(component, "close", None)
            if callable(close_fn):
                close_fn()
