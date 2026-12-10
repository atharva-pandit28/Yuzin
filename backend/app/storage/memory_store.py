from __future__ import annotations

from collections import deque
from dataclasses import dataclass, field
from datetime import datetime, timezone
import math
import threading
from typing import Any, Callable

from app.core.errors import BadRequestError, ConflictError, ForbiddenError, QuotaExceededError, RateLimitError
from app.storage.interfaces import (
    OwnershipStore,
    QuotaReservationOutcome,
    RateLimitCheckOutcome,
    RateLimitStore,
    SecurityStorageBundle,
    StorageCapability,
    UsageQuotaStore,
)


@dataclass
class _WindowBucket:
    timestamps: deque[float] = field(default_factory=deque)


class InMemoryRateLimitStore(RateLimitStore):
    """Development/test-only in-memory sliding-window rate limiter. NOT shared or restart-safe."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._buckets: dict[tuple[str, str], _WindowBucket] = {}

    def is_ready(self) -> tuple[bool, str]:
        return True, "in_memory_rate_limiter_dev_only"

    def check_and_increment(
        self,
        scope: str,
        key: str,
        limit: int,
        window_seconds: int,
        now_seconds: float,
    ) -> RateLimitCheckOutcome:
        clean_key = (key or "unknown").strip() or "unknown"
        bucket_id = (scope, clean_key)
        safe_limit = max(1, int(limit))
        safe_window = max(1, int(window_seconds))
        cutoff = now_seconds - safe_window
        with self._lock:
            bucket = self._buckets.get(bucket_id)
            if bucket is None:
                bucket = _WindowBucket()
                self._buckets[bucket_id] = bucket
            while bucket.timestamps and bucket.timestamps[0] <= cutoff:
                bucket.timestamps.popleft()
            if len(bucket.timestamps) >= safe_limit:
                oldest = bucket.timestamps[0]
                retry_after = max(1, int(math.ceil((oldest + safe_window) - now_seconds)))
                raise RateLimitError(
                    message=f"Too many requests for this {scope}. Please retry shortly.",
                    retry_after_seconds=retry_after,
                )
            bucket.timestamps.append(now_seconds)
            return RateLimitCheckOutcome(
                allowed=True,
                current_count=float(len(bucket.timestamps)),
                limit=safe_limit,
            )


@dataclass
class _InMemoryUserUsage:
    daily_requests: dict[str, int] = field(default_factory=dict)
    daily_tokens: dict[str, int] = field(default_factory=dict)
    monthly_requests: dict[str, int] = field(default_factory=dict)
    monthly_tokens: dict[str, int] = field(default_factory=dict)
    provider_requests: dict[str, int] = field(default_factory=dict)
    failure_counts: dict[str, int] = field(default_factory=dict)


@dataclass
class _IdempotencyRecord:
    status: str  # "in_flight" | "completed"
    response_payload: dict[str, Any] | None = None


class InMemoryUsageQuotaStore(UsageQuotaStore):
    """Development/test-only in-memory quota & idempotency store. NOT persistent or distributed."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._users: dict[str, _InMemoryUserUsage] = {}
        self._idempotency: dict[tuple[str, str], _IdempotencyRecord] = {}

    def is_ready(self) -> tuple[bool, str]:
        return True, "in_memory_quota_store_dev_only"

    @staticmethod
    def _keys(now_utc: datetime) -> tuple[str, str]:
        utc_dt = now_utc.astimezone(timezone.utc) if now_utc.tzinfo else now_utc.replace(tzinfo=timezone.utc)
        return utc_dt.strftime("%Y-%m-%d"), utc_dt.strftime("%Y-%m")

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
        date_key, month_key = self._keys(now_utc)
        idem_key = (uid, request_id)
        with self._lock:
            existing = self._idempotency.get(idem_key)
            if existing is not None and allow_idempotent_replay:
                if existing.status == "completed" and existing.response_payload is not None:
                    return QuotaReservationOutcome(
                        reservation_id=request_id,
                        is_duplicate_completed=True,
                        cached_response=dict(existing.response_payload),
                        date_key=date_key,
                        month_key=month_key,
                    )
                if existing.status == "in_flight":
                    raise ConflictError(
                        "DUPLICATE_REQUEST_IN_FLIGHT",
                        "An identical request_id is currently being processed.",
                    )

            user_usage = self._users.setdefault(uid, _InMemoryUserUsage())
            d_req = user_usage.daily_requests.get(date_key, 0)
            m_req = user_usage.monthly_requests.get(month_key, 0)
            d_tok = user_usage.daily_tokens.get(date_key, 0)
            m_tok = user_usage.monthly_tokens.get(month_key, 0)

            if d_req >= daily_request_limit:
                raise QuotaExceededError("Daily request quota reached for this account.")
            if m_req >= monthly_request_limit:
                raise QuotaExceededError("Monthly request quota reached for this account.")
            if d_tok >= daily_token_limit:
                raise QuotaExceededError("Daily token quota reached for this account.")
            if m_tok >= monthly_token_limit:
                raise QuotaExceededError("Monthly token quota reached for this account.")

            user_usage.daily_requests[date_key] = d_req + 1
            user_usage.monthly_requests[month_key] = m_req + 1
            self._idempotency[idem_key] = _IdempotencyRecord(status="in_flight")
            return QuotaReservationOutcome(
                reservation_id=request_id,
                is_duplicate_completed=False,
                date_key=date_key,
                month_key=month_key,
            )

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
        _ = (model_id, prompt_tokens, completion_tokens, latency_ms, estimated_cost_usd, tokens_reported_by_provider)
        date_key, month_key = self._keys(now_utc)
        with self._lock:
            user_usage = self._users.setdefault(uid, _InMemoryUserUsage())
            if total_tokens is not None and total_tokens > 0:
                user_usage.daily_tokens[date_key] = user_usage.daily_tokens.get(date_key, 0) + total_tokens
                user_usage.monthly_tokens[month_key] = user_usage.monthly_tokens.get(month_key, 0) + total_tokens
            user_usage.provider_requests[provider_id] = user_usage.provider_requests.get(provider_id, 0) + 1
            self._idempotency[(uid, request_id)] = _IdempotencyRecord(
                status="completed",
                response_payload=dict(response_payload) if response_payload is not None else None,
            )

    def record_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
        latency_ms: int,
        now_utc: datetime,
    ) -> None:
        _ = (now_utc, latency_ms)
        with self._lock:
            user_usage = self._users.setdefault(uid, _InMemoryUserUsage())
            user_usage.provider_requests[provider_id] = user_usage.provider_requests.get(provider_id, 0) + 1
            if failure_category:
                user_usage.failure_counts[failure_category] = user_usage.failure_counts.get(failure_category, 0) + 1
            self._idempotency.pop((uid, request_id), None)

    def get_summary(
        self,
        uid: str,
        limits: dict[str, int],
        now_utc: datetime,
    ) -> dict[str, Any]:
        date_key, month_key = self._keys(now_utc)
        with self._lock:
            user_usage = self._users.get(uid) or _InMemoryUserUsage()
            return {
                "contract_version": "v1",
                "owner_uid": uid,
                "date_key": date_key,
                "month_key": month_key,
                "daily_requests": user_usage.daily_requests.get(date_key, 0),
                "monthly_requests": user_usage.monthly_requests.get(month_key, 0),
                "daily_tokens": user_usage.daily_tokens.get(date_key, 0),
                "monthly_tokens": user_usage.monthly_tokens.get(month_key, 0),
                "limits": dict(limits),
                "provider_requests": dict(user_usage.provider_requests),
                "failure_counts": dict(user_usage.failure_counts),
            }

    def delete_user_usage(self, uid: str) -> int:
        with self._lock:
            removed = 1 if uid in self._users else 0
            self._users.pop(uid, None)
            to_del = [k for k in self._idempotency if k[0] == uid]
            for k in to_del:
                self._idempotency.pop(k, None)
            return removed + len(to_del)


class InMemoryOwnershipStore(OwnershipStore):
    """Development/test-only in-memory conversation ownership registry."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._owners: dict[str, str] = {}

    def is_ready(self) -> tuple[bool, str]:
        return True, "in_memory_ownership_store_dev_only"

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        clean_conv = (conversation_id or "").strip()
        clean_uid = (authenticated_uid or "").strip()
        if not clean_conv:
            raise BadRequestError("INVALID_CONVERSATION_ID", "conversation_id must not be empty.")
        if not clean_uid:
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")
        with self._lock:
            existing = self._owners.get(clean_conv)
            if existing is None:
                self._owners[clean_conv] = clean_uid
                return
            if existing != clean_uid:
                raise ForbiddenError(
                    "CONVERSATION_OWNERSHIP_VIOLATION",
                    "Access denied: conversation is unavailable for this account.",
                )

    def get_owner(self, conversation_id: str) -> str | None:
        with self._lock:
            return self._owners.get((conversation_id or "").strip())

    def delete_owner_records(self, authenticated_uid: str) -> int:
        with self._lock:
            targets = [cid for cid, owner in self._owners.items() if owner == authenticated_uid]
            for cid in targets:
                del self._owners[cid]
            return len(targets)


def build_in_memory_storage_bundle() -> SecurityStorageBundle:
    from app.storage.eval_stores import InMemoryEvaluationStore
    from app.storage.knowledge_stores import InMemoryKnowledgeStore
    from app.storage.memory_stores import InMemoryMemoryStore

    eval_store = InMemoryEvaluationStore()
    return SecurityStorageBundle(
        rate_limit_store=InMemoryRateLimitStore(),
        usage_quota_store=InMemoryUsageQuotaStore(),
        ownership_store=InMemoryOwnershipStore(),
        capability=StorageCapability(
            mode="memory",
            persistent_across_restarts=False,
            distributed_across_instances=False,
            is_production_approved=False,
            detail="Development/test-only in-memory storage; lost on restart and not shared across instances.",
        ),
        eval_history_store=eval_store,
        eval_policy_store=eval_store,
        knowledge_store=InMemoryKnowledgeStore(),
        memory_store=InMemoryMemoryStore(),
    )
