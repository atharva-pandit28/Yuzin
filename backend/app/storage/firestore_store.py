from __future__ import annotations

from datetime import datetime, timezone
import hashlib
import math
import time
from typing import Any, Callable

from app.core.errors import (
    BadRequestError,
    ConflictError,
    ForbiddenError,
    QuotaExceededError,
    RateLimitError,
    StorageUnavailableError,
)
from app.storage.interfaces import (
    OwnershipStore,
    QuotaReservationOutcome,
    RateLimitCheckOutcome,
    RateLimitStore,
    SecurityStorageBundle,
    StorageCapability,
    UsageQuotaStore,
)


def _hash_key(raw: str) -> str:
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def _utc_keys(now_utc: datetime) -> tuple[str, str]:
    utc_dt = now_utc.astimezone(timezone.utc) if now_utc.tzinfo else now_utc.replace(tzinfo=timezone.utc)
    return utc_dt.strftime("%Y-%m-%d"), utc_dt.strftime("%Y-%m")


class FirestoreSecurityStorage:
    """
    Distributed, persistent Firestore Admin-SDK storage backend for rate limiting, daily/monthly quotas,
    request idempotency, and conversation ownership binding.

    Collections used (under Firebase project database `database_id`; inaccessible to mobile clients
    because `firestore.rules` root defaults to `allow read, write: if false`):
      - `_yuzin_backend_rate_limits/{scope_and_key_hash}` (fixed-size 2-window counter document)
      - `_yuzin_backend_quotas_daily/{uid_hash}_{YYYY-MM-DD}`
      - `_yuzin_backend_quotas_monthly/{uid_hash}_{YYYY-MM}`
      - `_yuzin_backend_quotas_meta/{uid_hash}`
      - `_yuzin_backend_idempotency/{uid_req_hash}`
      - `_yuzin_backend_ownership/{conv_hash}`
    """

    def __init__(
        self,
        project_id: str,
        database_id: str,
        timeout_seconds: float = 5.0,
        max_transaction_attempts: int = 5,
        client: Any = None,
    ) -> None:
        self._project_id = project_id.strip()
        self._database_id = database_id.strip()
        self._timeout = max(0.2, float(timeout_seconds))
        self._max_attempts = max(1, min(int(max_transaction_attempts), 10))
        self._client: Any = client
        self._sdk_error: str | None = None
        if self._client is None:
            self._init_client()

    def _init_client(self) -> None:
        try:
            import firebase_admin  # type: ignore
            from firebase_admin import firestore as admin_firestore  # type: ignore

            if not firebase_admin._apps:  # noqa: SLF001
                options = {"projectId": self._project_id} if self._project_id else None
                firebase_admin.initialize_app(options=options)
            self._client = (
                admin_firestore.client(database_id=self._database_id)
                if self._database_id and self._database_id != "(default)"
                else admin_firestore.client()
            )
            self._sdk_error = None
        except Exception as exc:
            self._client = None
            self._sdk_error = f"{type(exc).__name__}: firebase_admin.firestore unavailable"

    def is_ready(self) -> tuple[bool, str]:
        if self._client is None:
            return False, self._sdk_error or "Firestore client uninitialized."
        return True, f"firestore_ready({self._database_id or '(default)'})"

    def _require_client(self) -> Any:
        if self._client is None:
            raise StorageUnavailableError(
                "Firestore persistent security store is unavailable.",
                retryable=True,
            )
        return self._client

    def _run_transaction(self, fn: Callable[[Any], Any]) -> Any:
        db = self._require_client()
        started = time.monotonic()
        last_exc: Exception | None = None
        for _attempt in range(self._max_attempts):
            if (time.monotonic() - started) > self._timeout:
                raise StorageUnavailableError(
                    "Persistent security storage transaction exceeded timeout.",
                    retryable=True,
                )
            tx = db.transaction()
            try:
                # Google Cloud Firestore `Transaction` uses `_clean_up` / `_begin` / `_commit` / `_rollback`.
                clean_up = getattr(tx, "_clean_up", None)
                if callable(clean_up):
                    clean_up()
                tx._begin()  # noqa: SLF001
                result = fn(tx)
                tx._commit()  # noqa: SLF001
                return result
            except (RateLimitError, QuotaExceededError, ConflictError, BadRequestError, ForbiddenError):
                try:
                    tx._rollback()  # noqa: SLF001
                except Exception:
                    pass
                raise
            except Exception as exc:
                try:
                    tx._rollback()  # noqa: SLF001
                except Exception:
                    pass
                name = type(exc).__name__
                if "Aborted" in name or "Contention" in name:
                    last_exc = exc
                    continue
                if "DeadlineExceeded" in name or isinstance(exc, TimeoutError):
                    raise StorageUnavailableError(
                        "Persistent security storage timed out.", retryable=True
                    ) from exc
                raise StorageUnavailableError(
                    "Persistent security storage transaction failed.", retryable=True
                ) from exc
        raise StorageUnavailableError(
            "Persistent security storage transaction conflict retries exhausted.",
            retryable=True,
        ) from last_exc

    def check_and_increment_rate_limit(
        self,
        scope: str,
        key: str,
        limit: int,
        window_seconds: int,
        now_seconds: float,
    ) -> RateLimitCheckOutcome:
        safe_limit = max(1, int(limit))
        safe_window = max(1, int(window_seconds))
        doc_id = f"{scope}_{_hash_key((key or 'unknown').strip() or 'unknown')}"
        curr_start = int(now_seconds // safe_window) * safe_window
        elapsed = max(0.0, now_seconds - curr_start)
        prev_weight = max(0.0, (safe_window - elapsed) / safe_window)
        db = self._require_client()
        doc_ref = db.collection("_yuzin_backend_rate_limits").document(doc_id)

        def _tx(tx: Any) -> RateLimitCheckOutcome:
            snap = doc_ref.get(transaction=tx)
            if snap.exists:
                data = snap.to_dict() or {}
                stored_start = int(data.get("window_start", 0))
                stored_curr = int(data.get("curr_count", 0))
                stored_prev = int(data.get("prev_count", 0))
                if stored_start == curr_start:
                    curr_count, prev_count = stored_curr, stored_prev
                elif stored_start == curr_start - safe_window:
                    curr_count, prev_count = 0, stored_curr
                else:
                    curr_count, prev_count = 0, 0
            else:
                curr_count, prev_count = 0, 0

            weighted = curr_count + (prev_count * prev_weight)
            if math.floor(weighted + 1e-9) >= safe_limit:
                retry_after = max(1, int(math.ceil(safe_window - elapsed)))
                raise RateLimitError(
                    message=f"Too many requests for this {scope}. Please retry shortly.",
                    retry_after_seconds=retry_after,
                )
            tx.set(
                doc_ref,
                {
                    "scope": scope,
                    "window_start": curr_start,
                    "curr_count": curr_count + 1,
                    "prev_count": prev_count,
                    "updated_at_ms": int(now_seconds * 1000),
                },
            )
            return RateLimitCheckOutcome(allowed=True, current_count=weighted + 1.0, limit=safe_limit)

        return self._run_transaction(_tx)

    def begin_or_replay_quota(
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
        date_key, month_key = _utc_keys(now_utc)
        uid_hash = _hash_key(uid)
        idem_id = _hash_key(f"{uid}:{request_id}")
        db = self._require_client()
        daily_ref = db.collection("_yuzin_backend_quotas_daily").document(f"{uid_hash}_{date_key}")
        monthly_ref = db.collection("_yuzin_backend_quotas_monthly").document(f"{uid_hash}_{month_key}")
        idem_ref = db.collection("_yuzin_backend_idempotency").document(idem_id)
        now_ms = int(now_utc.timestamp() * 1000)

        def _tx(tx: Any) -> QuotaReservationOutcome:
            if allow_idempotent_replay:
                idem_snap = idem_ref.get(transaction=tx)
                if idem_snap.exists:
                    idata = idem_snap.to_dict() or {}
                    status = idata.get("status")
                    if status == "completed" and isinstance(idata.get("response_payload"), dict):
                        return QuotaReservationOutcome(
                            reservation_id=request_id,
                            is_duplicate_completed=True,
                            cached_response=dict(idata["response_payload"]),
                            date_key=date_key,
                            month_key=month_key,
                        )
                    if status == "in_flight":
                        raise ConflictError(
                            "DUPLICATE_REQUEST_IN_FLIGHT",
                            "An identical request_id is currently being processed.",
                        )

            d_snap = daily_ref.get(transaction=tx)
            m_snap = monthly_ref.get(transaction=tx)
            d_data = (d_snap.to_dict() or {}) if d_snap.exists else {}
            m_data = (m_snap.to_dict() or {}) if m_snap.exists else {}
            d_req = int(d_data.get("requests", 0))
            d_tok = int(d_data.get("tokens", 0))
            m_req = int(m_data.get("requests", 0))
            m_tok = int(m_data.get("tokens", 0))

            if d_req >= daily_request_limit:
                raise QuotaExceededError("Daily request quota reached for this account.")
            if m_req >= monthly_request_limit:
                raise QuotaExceededError("Monthly request quota reached for this account.")
            if d_tok >= daily_token_limit:
                raise QuotaExceededError("Daily token quota reached for this account.")
            if m_tok >= monthly_token_limit:
                raise QuotaExceededError("Monthly token quota reached for this account.")

            tx.set(
                daily_ref,
                {"uid_hash": uid_hash, "date_key": date_key, "requests": d_req + 1, "tokens": d_tok},
            )
            tx.set(
                monthly_ref,
                {"uid_hash": uid_hash, "month_key": month_key, "requests": m_req + 1, "tokens": m_tok},
            )
            tx.set(
                idem_ref,
                {
                    "uid_hash": uid_hash,
                    "request_id": request_id,
                    "status": "in_flight",
                    "updated_at_ms": now_ms,
                },
            )
            return QuotaReservationOutcome(
                reservation_id=request_id,
                is_duplicate_completed=False,
                date_key=date_key,
                month_key=month_key,
            )

        return self._run_transaction(_tx)

    def commit_quota_success(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        total_tokens: int | None,
        response_payload: dict[str, Any] | None,
        now_utc: datetime,
    ) -> None:
        date_key, month_key = _utc_keys(now_utc)
        uid_hash = _hash_key(uid)
        idem_id = _hash_key(f"{uid}:{request_id}")
        tokens_add = int(total_tokens) if total_tokens is not None and total_tokens > 0 else 0
        db = self._require_client()
        daily_ref = db.collection("_yuzin_backend_quotas_daily").document(f"{uid_hash}_{date_key}")
        monthly_ref = db.collection("_yuzin_backend_quotas_monthly").document(f"{uid_hash}_{month_key}")
        meta_ref = db.collection("_yuzin_backend_quotas_meta").document(uid_hash)
        idem_ref = db.collection("_yuzin_backend_idempotency").document(idem_id)
        now_ms = int(now_utc.timestamp() * 1000)

        def _tx(tx: Any) -> None:
            d_snap = daily_ref.get(transaction=tx)
            m_snap = monthly_ref.get(transaction=tx)
            meta_snap = meta_ref.get(transaction=tx)

            d_data = (d_snap.to_dict() or {}) if d_snap.exists else {}
            m_data = (m_snap.to_dict() or {}) if m_snap.exists else {}
            meta_data = (meta_snap.to_dict() or {}) if meta_snap.exists else {}

            if tokens_add > 0:
                tx.set(
                    daily_ref,
                    {
                        "uid_hash": uid_hash,
                        "date_key": date_key,
                        "requests": int(d_data.get("requests", 0)),
                        "tokens": int(d_data.get("tokens", 0)) + tokens_add,
                    },
                )
                tx.set(
                    monthly_ref,
                    {
                        "uid_hash": uid_hash,
                        "month_key": month_key,
                        "requests": int(m_data.get("requests", 0)),
                        "tokens": int(m_data.get("tokens", 0)) + tokens_add,
                    },
                )
            providers = dict(meta_data.get("provider_requests") or {})
            failures = dict(meta_data.get("failure_counts") or {})
            providers[provider_id] = int(providers.get(provider_id, 0)) + 1
            tx.set(
                meta_ref,
                {"uid_hash": uid_hash, "provider_requests": providers, "failure_counts": failures},
            )
            tx.set(
                idem_ref,
                {
                    "uid_hash": uid_hash,
                    "request_id": request_id,
                    "status": "completed",
                    "response_payload": response_payload,
                    "updated_at_ms": now_ms,
                },
            )

        self._run_transaction(_tx)

    def record_quota_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
    ) -> None:
        uid_hash = _hash_key(uid)
        idem_id = _hash_key(f"{uid}:{request_id}")
        db = self._require_client()
        meta_ref = db.collection("_yuzin_backend_quotas_meta").document(uid_hash)
        idem_ref = db.collection("_yuzin_backend_idempotency").document(idem_id)

        def _tx(tx: Any) -> None:
            meta_snap = meta_ref.get(transaction=tx)
            meta_data = (meta_snap.to_dict() or {}) if meta_snap.exists else {}
            providers = dict(meta_data.get("provider_requests") or {})
            failures = dict(meta_data.get("failure_counts") or {})
            providers[provider_id] = int(providers.get(provider_id, 0)) + 1
            if failure_category:
                failures[failure_category] = int(failures.get(failure_category, 0)) + 1
            tx.set(
                meta_ref,
                {"uid_hash": uid_hash, "provider_requests": providers, "failure_counts": failures},
            )
            tx.delete(idem_ref)

        self._run_transaction(_tx)

    def get_usage_summary(
        self,
        uid: str,
        limits: dict[str, int],
        now_utc: datetime,
    ) -> dict[str, Any]:
        date_key, month_key = _utc_keys(now_utc)
        uid_hash = _hash_key(uid)
        db = self._require_client()
        try:
            d_snap = db.collection("_yuzin_backend_quotas_daily").document(f"{uid_hash}_{date_key}").get()
            m_snap = db.collection("_yuzin_backend_quotas_monthly").document(f"{uid_hash}_{month_key}").get()
            meta_snap = db.collection("_yuzin_backend_quotas_meta").document(uid_hash).get()
        except Exception as exc:
            raise StorageUnavailableError("Unable to query Firestore usage summary.", retryable=True) from exc

        d_data = (d_snap.to_dict() or {}) if d_snap.exists else {}
        m_data = (m_snap.to_dict() or {}) if m_snap.exists else {}
        meta_data = (meta_snap.to_dict() or {}) if meta_snap.exists else {}
        return {
            "contract_version": "v1",
            "owner_uid": uid,
            "date_key": date_key,
            "month_key": month_key,
            "daily_requests": int(d_data.get("requests", 0)),
            "monthly_requests": int(m_data.get("requests", 0)),
            "daily_tokens": int(d_data.get("tokens", 0)),
            "monthly_tokens": int(m_data.get("tokens", 0)),
            "limits": dict(limits),
            "provider_requests": dict(meta_data.get("provider_requests") or {}),
            "failure_counts": dict(meta_data.get("failure_counts") or {}),
        }

    def delete_user_usage(self, uid: str) -> int:
        uid_hash = _hash_key(uid)
        db = self._require_client()
        deleted = 0
        try:
            for coll in (
                "_yuzin_backend_quotas_daily",
                "_yuzin_backend_quotas_monthly",
                "_yuzin_backend_idempotency",
            ):
                for snap in db.collection(coll).where("uid_hash", "==", uid_hash).stream():
                    snap.reference.delete()
                    deleted += 1
            meta_ref = db.collection("_yuzin_backend_quotas_meta").document(uid_hash)
            if meta_ref.get().exists:
                meta_ref.delete()
                deleted += 1
        except Exception as exc:
            raise StorageUnavailableError("Unable to delete Firestore usage records.", retryable=True) from exc
        return deleted

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        clean_conv = (conversation_id or "").strip()
        clean_uid = (authenticated_uid or "").strip()
        if not clean_conv:
            raise BadRequestError("INVALID_CONVERSATION_ID", "conversation_id must not be empty.")
        if not clean_uid:
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")

        uid_hash = _hash_key(clean_uid)
        conv_hash = _hash_key(clean_conv)
        db = self._require_client()
        doc_ref = db.collection("_yuzin_backend_ownership").document(conv_hash)

        def _tx(tx: Any) -> None:
            snap = doc_ref.get(transaction=tx)
            if not snap.exists:
                tx.set(
                    doc_ref,
                    {
                        "conversation_id_hash": conv_hash,
                        "owner_uid_hash": uid_hash,
                        "created_at_ms": int(time.time() * 1000),
                    },
                )
                return
            existing_hash = str((snap.to_dict() or {}).get("owner_uid_hash") or "")
            if existing_hash != uid_hash:
                # Deliberately do not reveal whether another user's conversation exists.
                raise ForbiddenError(
                    "CONVERSATION_OWNERSHIP_VIOLATION",
                    "Access denied: conversation is unavailable for this account.",
                )

        self._run_transaction(_tx)

    def get_owner(self, conversation_id: str) -> str | None:
        # Firestore ownership stores hashed owner identity (`owner_uid_hash`) for privacy isolation.
        # Callers use `assert_and_bind_owner` rather than reading raw UIDs.
        conv_hash = _hash_key((conversation_id or "").strip())
        db = self._require_client()
        try:
            snap = db.collection("_yuzin_backend_ownership").document(conv_hash).get()
            if not snap.exists:
                return None
            return str((snap.to_dict() or {}).get("owner_uid_hash") or "") or None
        except Exception as exc:
            raise StorageUnavailableError("Ownership lookup failed.", retryable=True) from exc

    def delete_owner_records(self, authenticated_uid: str) -> int:
        uid_hash = _hash_key(authenticated_uid)
        db = self._require_client()
        deleted = 0
        try:
            for snap in db.collection("_yuzin_backend_ownership").where("owner_uid_hash", "==", uid_hash).stream():
                snap.reference.delete()
                deleted += 1
        except Exception as exc:
            raise StorageUnavailableError("Unable to delete Firestore ownership records.", retryable=True) from exc
        return deleted


class _FirestoreRateLimitAdapter(RateLimitStore):
    def __init__(self, core: FirestoreSecurityStorage) -> None:
        self._core = core

    def is_ready(self) -> tuple[bool, str]:
        return self._core.is_ready()

    def check_and_increment(
        self, scope: str, key: str, limit: int, window_seconds: int, now_seconds: float
    ) -> RateLimitCheckOutcome:
        return self._core.check_and_increment_rate_limit(scope, key, limit, window_seconds, now_seconds)


class _FirestoreUsageQuotaAdapter(UsageQuotaStore):
    def __init__(self, core: FirestoreSecurityStorage) -> None:
        self._core = core

    def is_ready(self) -> tuple[bool, str]:
        return self._core.is_ready()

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
        return self._core.begin_or_replay_quota(
            uid,
            request_id,
            daily_request_limit,
            monthly_request_limit,
            daily_token_limit,
            monthly_token_limit,
            now_utc,
            allow_idempotent_replay=allow_idempotent_replay,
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
        self._core.commit_quota_success(uid, request_id, provider_id, total_tokens, response_payload, now_utc)

    def record_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
        latency_ms: int,
        now_utc: datetime,
    ) -> None:
        _ = (latency_ms, now_utc)
        self._core.record_quota_failure(uid, request_id, provider_id, failure_category)

    def get_summary(self, uid: str, limits: dict[str, int], now_utc: datetime) -> dict[str, Any]:
        return self._core.get_usage_summary(uid, limits, now_utc)

    def delete_user_usage(self, uid: str) -> int:
        return self._core.delete_user_usage(uid)


class _FirestoreOwnershipAdapter(OwnershipStore):
    def __init__(self, core: FirestoreSecurityStorage) -> None:
        self._core = core

    def is_ready(self) -> tuple[bool, str]:
        return self._core.is_ready()

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        self._core.assert_and_bind_owner(conversation_id, authenticated_uid)

    def get_owner(self, conversation_id: str) -> str | None:
        return self._core.get_owner(conversation_id)

    def delete_owner_records(self, authenticated_uid: str) -> int:
        return self._core.delete_owner_records(authenticated_uid)


def build_firestore_storage_bundle(
    project_id: str,
    database_id: str,
    timeout_seconds: float = 5.0,
    client: Any = None,
) -> SecurityStorageBundle:
    from app.storage.eval_stores import FirestoreEvaluationStore
    from app.storage.knowledge_stores import FirestoreKnowledgeStore
    from app.storage.memory_stores import FirestoreMemoryStore

    core = FirestoreSecurityStorage(
        project_id=project_id,
        database_id=database_id,
        timeout_seconds=timeout_seconds,
        client=client,
    )
    eval_store = FirestoreEvaluationStore(core)
    knowledge_store = FirestoreKnowledgeStore(core)
    memory_store = FirestoreMemoryStore(core)
    return SecurityStorageBundle(
        rate_limit_store=_FirestoreRateLimitAdapter(core),
        usage_quota_store=_FirestoreUsageQuotaAdapter(core),
        ownership_store=_FirestoreOwnershipAdapter(core),
        capability=StorageCapability(
            mode="firestore",
            persistent_across_restarts=True,
            distributed_across_instances=True,
            is_production_approved=True,
            detail="Firestore Admin SDK transactional persistent storage shared across instances.",
        ),
        eval_history_store=eval_store,
        eval_policy_store=eval_store,
        knowledge_store=knowledge_store,
        memory_store=memory_store,
    )
