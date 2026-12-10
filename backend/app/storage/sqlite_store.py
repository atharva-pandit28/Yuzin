from __future__ import annotations

from datetime import datetime, timezone
import hashlib
import json
import math
from pathlib import Path
import sqlite3
import threading
import time
from typing import Any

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


def _utc_keys(now_utc: datetime) -> tuple[str, str]:
    utc_dt = now_utc.astimezone(timezone.utc) if now_utc.tzinfo else now_utc.replace(tzinfo=timezone.utc)
    return utc_dt.strftime("%Y-%m-%d"), utc_dt.strftime("%Y-%m")


def _hash_id(raw: str) -> str:
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


class SqliteSharedSecurityStorage:
    """
    WAL-mode SQLite transactional security storage for local multi-process and restart testing.
    Uses `BEGIN IMMEDIATE` transactions so multiple OS processes on the same host share atomic
    rate limits, daily/monthly quotas, idempotency records, and conversation ownership bindings.

    NOT approved for multi-instance Cloud Run horizontal scaling (`distributed_across_instances=False`).
    """

    def __init__(self, db_path: str | Path, timeout_seconds: float = 5.0) -> None:
        self._db_path = Path(db_path)
        self._timeout = max(0.05, float(timeout_seconds))
        self._init_lock = threading.Lock()
        self._closed = False
        self._init_error: str | None = None
        try:
            self._db_path.parent.mkdir(parents=True, exist_ok=True)
            conn = self._connect()
            try:
                conn.execute("PRAGMA journal_mode=WAL;")
                conn.execute("PRAGMA synchronous=NORMAL;")
                conn.executescript(
                    """
                    CREATE TABLE IF NOT EXISTS rate_limits (
                        bucket_key TEXT PRIMARY KEY,
                        window_start INTEGER NOT NULL,
                        curr_count INTEGER NOT NULL,
                        prev_count INTEGER NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS quota_daily (
                        uid TEXT NOT NULL,
                        date_key TEXT NOT NULL,
                        requests INTEGER NOT NULL DEFAULT 0,
                        tokens INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (uid, date_key)
                    );
                    CREATE TABLE IF NOT EXISTS quota_monthly (
                        uid TEXT NOT NULL,
                        month_key TEXT NOT NULL,
                        requests INTEGER NOT NULL DEFAULT 0,
                        tokens INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (uid, month_key)
                    );
                    CREATE TABLE IF NOT EXISTS quota_user_meta (
                        uid TEXT PRIMARY KEY,
                        provider_requests_json TEXT NOT NULL DEFAULT '{}',
                        failure_counts_json TEXT NOT NULL DEFAULT '{}'
                    );
                    CREATE TABLE IF NOT EXISTS ownership (
                        conversation_id TEXT PRIMARY KEY,
                        owner_uid TEXT NOT NULL,
                        created_at_ms INTEGER NOT NULL
                    );
                    CREATE TABLE IF NOT EXISTS idempotency (
                        uid TEXT NOT NULL,
                        request_id TEXT NOT NULL,
                        status TEXT NOT NULL,
                        response_json TEXT,
                        updated_at_ms INTEGER NOT NULL,
                        PRIMARY KEY (uid, request_id)
                    );
                    """
                )
                conn.commit()
            finally:
                conn.close()
        except Exception as exc:
            self._init_error = f"{type(exc).__name__}: failed to initialize sqlite security storage"

    def _connect(self) -> sqlite3.Connection:
        if self._closed or self._init_error is not None:
            raise StorageUnavailableError("SQLite shared security storage is closed or unavailable.")
        conn = sqlite3.connect(
            str(self._db_path),
            timeout=self._timeout,
            isolation_level=None,
            check_same_thread=False,
        )
        conn.execute(f"PRAGMA busy_timeout = {int(self._timeout * 1000)};")
        return conn

    def is_ready(self) -> tuple[bool, str]:
        if self._closed:
            return False, "sqlite_storage_closed"
        if self._init_error is not None:
            return False, self._init_error
        try:
            conn = self._connect()
            try:
                conn.execute("SELECT 1;").fetchone()
            finally:
                conn.close()
            return True, "sqlite_wal_ready"
        except Exception as exc:
            return False, f"{type(exc).__name__}: sqlite readiness probe failed"

    def close(self) -> None:
        self._closed = True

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
        bucket_key = f"{scope}:{_hash_id((key or 'unknown').strip() or 'unknown')}"
        curr_start = int(now_seconds // safe_window) * safe_window
        elapsed = max(0.0, now_seconds - curr_start)
        prev_weight = max(0.0, (safe_window - elapsed) / safe_window)

        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            row = conn.execute(
                "SELECT window_start, curr_count, prev_count FROM rate_limits WHERE bucket_key = ?;",
                (bucket_key,),
            ).fetchone()
            if row is None:
                curr_count = 0
                prev_count = 0
            else:
                stored_start, stored_curr, stored_prev = int(row[0]), int(row[1]), int(row[2])
                if stored_start == curr_start:
                    curr_count, prev_count = stored_curr, stored_prev
                elif stored_start == curr_start - safe_window:
                    curr_count, prev_count = 0, stored_curr
                else:
                    curr_count, prev_count = 0, 0

            weighted = curr_count + (prev_count * prev_weight)
            if math.floor(weighted + 1e-9) >= safe_limit:
                conn.execute("ROLLBACK;")
                retry_after = max(1, int(math.ceil(safe_window - elapsed)))
                raise RateLimitError(
                    message=f"Too many requests for this {scope}. Please retry shortly.",
                    retry_after_seconds=retry_after,
                )

            new_curr = curr_count + 1
            conn.execute(
                """
                INSERT INTO rate_limits(bucket_key, window_start, curr_count, prev_count)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(bucket_key) DO UPDATE SET
                    window_start = excluded.window_start,
                    curr_count = excluded.curr_count,
                    prev_count = excluded.prev_count;
                """,
                (bucket_key, curr_start, new_curr, prev_count),
            )
            conn.execute("COMMIT;")
            return RateLimitCheckOutcome(
                allowed=True,
                current_count=weighted + 1.0,
                limit=safe_limit,
            )
        except RateLimitError:
            raise
        except StorageUnavailableError:
            raise
        except sqlite3.OperationalError as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError(
                "Security rate-limit store timed out or failed.", retryable=True
            ) from exc
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError(
                "Security rate-limit store encountered an error.", retryable=True
            ) from exc
        finally:
            if conn is not None:
                conn.close()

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
        now_ms = int(now_utc.timestamp() * 1000)
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")

            if allow_idempotent_replay:
                idem_row = conn.execute(
                    "SELECT status, response_json FROM idempotency WHERE uid = ? AND request_id = ?;",
                    (uid, request_id),
                ).fetchone()
                if idem_row is not None:
                    status, resp_json = str(idem_row[0]), idem_row[1]
                    if status == "completed" and resp_json:
                        conn.execute("ROLLBACK;")
                        return QuotaReservationOutcome(
                            reservation_id=request_id,
                            is_duplicate_completed=True,
                            cached_response=json.loads(resp_json),
                            date_key=date_key,
                            month_key=month_key,
                        )
                    if status == "in_flight":
                        conn.execute("ROLLBACK;")
                        raise ConflictError(
                            "DUPLICATE_REQUEST_IN_FLIGHT",
                            "An identical request_id is currently being processed.",
                        )

            d_row = conn.execute(
                "SELECT requests, tokens FROM quota_daily WHERE uid = ? AND date_key = ?;",
                (uid, date_key),
            ).fetchone()
            m_row = conn.execute(
                "SELECT requests, tokens FROM quota_monthly WHERE uid = ? AND month_key = ?;",
                (uid, month_key),
            ).fetchone()
            d_req, d_tok = (int(d_row[0]), int(d_row[1])) if d_row else (0, 0)
            m_req, m_tok = (int(m_row[0]), int(m_row[1])) if m_row else (0, 0)

            if d_req >= daily_request_limit:
                conn.execute("ROLLBACK;")
                raise QuotaExceededError("Daily request quota reached for this account.")
            if m_req >= monthly_request_limit:
                conn.execute("ROLLBACK;")
                raise QuotaExceededError("Monthly request quota reached for this account.")
            if d_tok >= daily_token_limit:
                conn.execute("ROLLBACK;")
                raise QuotaExceededError("Daily token quota reached for this account.")
            if m_tok >= monthly_token_limit:
                conn.execute("ROLLBACK;")
                raise QuotaExceededError("Monthly token quota reached for this account.")

            conn.execute(
                """
                INSERT INTO quota_daily(uid, date_key, requests, tokens)
                VALUES (?, ?, 1, 0)
                ON CONFLICT(uid, date_key) DO UPDATE SET requests = quota_daily.requests + 1;
                """,
                (uid, date_key),
            )
            conn.execute(
                """
                INSERT INTO quota_monthly(uid, month_key, requests, tokens)
                VALUES (?, ?, 1, 0)
                ON CONFLICT(uid, month_key) DO UPDATE SET requests = quota_monthly.requests + 1;
                """,
                (uid, month_key),
            )
            conn.execute(
                """
                INSERT INTO idempotency(uid, request_id, status, response_json, updated_at_ms)
                VALUES (?, ?, 'in_flight', NULL, ?)
                ON CONFLICT(uid, request_id) DO UPDATE SET
                    status = 'in_flight',
                    response_json = NULL,
                    updated_at_ms = excluded.updated_at_ms;
                """,
                (uid, request_id, now_ms),
            )
            conn.execute("COMMIT;")
            return QuotaReservationOutcome(
                reservation_id=request_id,
                is_duplicate_completed=False,
                date_key=date_key,
                month_key=month_key,
            )
        except (QuotaExceededError, ConflictError, StorageUnavailableError):
            raise
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Quota storage operation failed.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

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
        now_ms = int(now_utc.timestamp() * 1000)
        tokens_add = int(total_tokens) if total_tokens is not None and total_tokens > 0 else 0
        resp_serialized = json.dumps(response_payload) if response_payload is not None else None
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            if tokens_add > 0:
                conn.execute(
                    """
                    INSERT INTO quota_daily(uid, date_key, requests, tokens)
                    VALUES (?, ?, 0, ?)
                    ON CONFLICT(uid, date_key) DO UPDATE SET tokens = quota_daily.tokens + ?;
                    """,
                    (uid, date_key, tokens_add, tokens_add),
                )
                conn.execute(
                    """
                    INSERT INTO quota_monthly(uid, month_key, requests, tokens)
                    VALUES (?, ?, 0, ?)
                    ON CONFLICT(uid, month_key) DO UPDATE SET tokens = quota_monthly.tokens + ?;
                    """,
                    (uid, month_key, tokens_add, tokens_add),
                )
            meta_row = conn.execute(
                "SELECT provider_requests_json, failure_counts_json FROM quota_user_meta WHERE uid = ?;",
                (uid,),
            ).fetchone()
            providers = json.loads(meta_row[0]) if meta_row else {}
            failures = json.loads(meta_row[1]) if meta_row else {}
            providers[provider_id] = int(providers.get(provider_id, 0)) + 1
            conn.execute(
                """
                INSERT INTO quota_user_meta(uid, provider_requests_json, failure_counts_json)
                VALUES (?, ?, ?)
                ON CONFLICT(uid) DO UPDATE SET
                    provider_requests_json = excluded.provider_requests_json,
                    failure_counts_json = excluded.failure_counts_json;
                """,
                (uid, json.dumps(providers), json.dumps(failures)),
            )
            conn.execute(
                """
                UPDATE idempotency SET status = 'completed', response_json = ?, updated_at_ms = ?
                WHERE uid = ? AND request_id = ?;
                """,
                (resp_serialized, now_ms, uid, request_id),
            )
            conn.execute("COMMIT;")
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Quota commit operation failed.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def record_quota_failure(
        self,
        uid: str,
        request_id: str,
        provider_id: str,
        failure_category: str,
    ) -> None:
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            meta_row = conn.execute(
                "SELECT provider_requests_json, failure_counts_json FROM quota_user_meta WHERE uid = ?;",
                (uid,),
            ).fetchone()
            providers = json.loads(meta_row[0]) if meta_row else {}
            failures = json.loads(meta_row[1]) if meta_row else {}
            providers[provider_id] = int(providers.get(provider_id, 0)) + 1
            if failure_category:
                failures[failure_category] = int(failures.get(failure_category, 0)) + 1
            conn.execute(
                """
                INSERT INTO quota_user_meta(uid, provider_requests_json, failure_counts_json)
                VALUES (?, ?, ?)
                ON CONFLICT(uid) DO UPDATE SET
                    provider_requests_json = excluded.provider_requests_json,
                    failure_counts_json = excluded.failure_counts_json;
                """,
                (uid, json.dumps(providers), json.dumps(failures)),
            )
            conn.execute(
                "DELETE FROM idempotency WHERE uid = ? AND request_id = ?;",
                (uid, request_id),
            )
            conn.execute("COMMIT;")
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Quota failure update failed.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def get_usage_summary(
        self,
        uid: str,
        limits: dict[str, int],
        now_utc: datetime,
    ) -> dict[str, Any]:
        date_key, month_key = _utc_keys(now_utc)
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            d_row = conn.execute(
                "SELECT requests, tokens FROM quota_daily WHERE uid = ? AND date_key = ?;",
                (uid, date_key),
            ).fetchone()
            m_row = conn.execute(
                "SELECT requests, tokens FROM quota_monthly WHERE uid = ? AND month_key = ?;",
                (uid, month_key),
            ).fetchone()
            meta_row = conn.execute(
                "SELECT provider_requests_json, failure_counts_json FROM quota_user_meta WHERE uid = ?;",
                (uid,),
            ).fetchone()
            return {
                "contract_version": "v1",
                "owner_uid": uid,
                "date_key": date_key,
                "month_key": month_key,
                "daily_requests": int(d_row[0]) if d_row else 0,
                "monthly_requests": int(m_row[0]) if m_row else 0,
                "daily_tokens": int(d_row[1]) if d_row else 0,
                "monthly_tokens": int(m_row[1]) if m_row else 0,
                "limits": dict(limits),
                "provider_requests": json.loads(meta_row[0]) if meta_row else {},
                "failure_counts": json.loads(meta_row[1]) if meta_row else {},
            }
        except StorageUnavailableError:
            raise
        except Exception as exc:
            raise StorageUnavailableError("Unable to read usage summary.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def delete_user_usage(self, uid: str) -> int:
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            total = 0
            for tbl in ("quota_daily", "quota_monthly", "quota_user_meta", "idempotency"):
                cur = conn.execute(f"DELETE FROM {tbl} WHERE uid = ?;", (uid,))  # noqa: S608
                total += max(0, cur.rowcount)
            conn.execute("COMMIT;")
            return total
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Unable to delete user usage records.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        clean_conv = (conversation_id or "").strip()
        clean_uid = (authenticated_uid or "").strip()
        if not clean_conv:
            raise BadRequestError("INVALID_CONVERSATION_ID", "conversation_id must not be empty.")
        if not clean_uid:
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")
        now_ms = int(time.time() * 1000)
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                "INSERT OR IGNORE INTO ownership(conversation_id, owner_uid, created_at_ms) VALUES (?, ?, ?);",
                (clean_conv, clean_uid, now_ms),
            )
            row = conn.execute(
                "SELECT owner_uid FROM ownership WHERE conversation_id = ?;",
                (clean_conv,),
            ).fetchone()
            conn.execute("COMMIT;")
            if row is None or str(row[0]) != clean_uid:
                raise ForbiddenError(
                    "CONVERSATION_OWNERSHIP_VIOLATION",
                    "Access denied: conversation is unavailable for this account.",
                )
        except (BadRequestError, ForbiddenError, StorageUnavailableError):
            raise
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Ownership verification store unavailable.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def get_owner(self, conversation_id: str) -> str | None:
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            row = conn.execute(
                "SELECT owner_uid FROM ownership WHERE conversation_id = ?;",
                ((conversation_id or "").strip(),),
            ).fetchone()
            return str(row[0]) if row else None
        except StorageUnavailableError:
            raise
        except Exception as exc:
            raise StorageUnavailableError("Ownership lookup failed.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def delete_owner_records(self, authenticated_uid: str) -> int:
        conn: sqlite3.Connection | None = None
        try:
            conn = self._connect()
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute("DELETE FROM ownership WHERE owner_uid = ?;", (authenticated_uid,))
            deleted = max(0, cur.rowcount)
            conn.execute("COMMIT;")
            return deleted
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Ownership cleanup failed.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()


class _SqliteRateLimitAdapter(RateLimitStore):
    def __init__(self, core: SqliteSharedSecurityStorage) -> None:
        self._core = core

    def is_ready(self) -> tuple[bool, str]:
        return self._core.is_ready()

    def check_and_increment(
        self, scope: str, key: str, limit: int, window_seconds: int, now_seconds: float
    ) -> RateLimitCheckOutcome:
        return self._core.check_and_increment_rate_limit(scope, key, limit, window_seconds, now_seconds)

    def close(self) -> None:
        self._core.close()


class _SqliteUsageQuotaAdapter(UsageQuotaStore):
    def __init__(self, core: SqliteSharedSecurityStorage) -> None:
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


class _SqliteOwnershipAdapter(OwnershipStore):
    def __init__(self, core: SqliteSharedSecurityStorage) -> None:
        self._core = core

    def is_ready(self) -> tuple[bool, str]:
        return self._core.is_ready()

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        self._core.assert_and_bind_owner(conversation_id, authenticated_uid)

    def get_owner(self, conversation_id: str) -> str | None:
        return self._core.get_owner(conversation_id)

    def delete_owner_records(self, authenticated_uid: str) -> int:
        return self._core.delete_owner_records(authenticated_uid)


def build_sqlite_storage_bundle(db_path: str | Path, timeout_seconds: float = 5.0) -> SecurityStorageBundle:
    from app.storage.eval_stores import SqliteEvaluationStore
    from app.storage.knowledge_stores import SqliteKnowledgeStore
    from app.storage.memory_stores import SqliteMemoryStore

    core = SqliteSharedSecurityStorage(db_path=db_path, timeout_seconds=timeout_seconds)
    eval_store = SqliteEvaluationStore(core)
    knowledge_store = SqliteKnowledgeStore(core)
    memory_store = SqliteMemoryStore(core)
    return SecurityStorageBundle(
        rate_limit_store=_SqliteRateLimitAdapter(core),
        usage_quota_store=_SqliteUsageQuotaAdapter(core),
        ownership_store=_SqliteOwnershipAdapter(core),
        capability=StorageCapability(
            mode="sqlite_local",
            persistent_across_restarts=True,
            distributed_across_instances=False,
            is_production_approved=False,
            detail="WAL SQLite single-host persistent store; suitable for local multi-process tests, not Cloud Run horizontal scale.",
        ),
        eval_history_store=eval_store,
        eval_policy_store=eval_store,
        knowledge_store=knowledge_store,
        memory_store=memory_store,
    )
