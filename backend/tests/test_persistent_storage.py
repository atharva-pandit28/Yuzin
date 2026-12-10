from __future__ import annotations

from datetime import datetime, timezone
import json
import os
import tempfile
import unittest
from typing import Any

from app.api.dispatcher import HttpRequest
from app.core.errors import ConflictError, ForbiddenError, QuotaExceededError, RateLimitError, StorageUnavailableError
from app.main import build_dispatcher
from app.storage.firestore_store import FirestoreSecurityStorage, build_firestore_storage_bundle
from app.storage.sqlite_store import SqliteSharedSecurityStorage, build_sqlite_storage_bundle
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FakeAppCheckVerifier,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


# ---------------------------------------------------------------------------
# Deterministic mock Firestore client simulating optimistic concurrency,
# Aborted transaction conflicts, and DeadlineExceeded timeouts.
# ---------------------------------------------------------------------------


class _AbortedError(Exception):
    pass


_AbortedError.__name__ = "Aborted"


class _DeadlineExceededError(Exception):
    pass


_DeadlineExceededError.__name__ = "DeadlineExceeded"


class _MockSnapshot:
    def __init__(self, doc_ref: "_MockDocRef", data: dict[str, Any] | None) -> None:
        self.reference = doc_ref
        self._data = dict(data) if data is not None else None

    @property
    def exists(self) -> bool:
        return self._data is not None

    def to_dict(self) -> dict[str, Any] | None:
        return dict(self._data) if self._data is not None else None


class _MockDocRef:
    def __init__(self, db: "_MockFirestoreClient", collection_name: str, doc_id: str) -> None:
        self._db = db
        self._collection = collection_name
        self.id = doc_id

    def get(self, transaction: "_MockTransaction | None" = None) -> _MockSnapshot:
        _ = transaction
        col = self._db.data.setdefault(self._collection, {})
        return _MockSnapshot(self, col.get(self.id))

    def delete(self) -> None:
        col = self._db.data.setdefault(self._collection, {})
        col.pop(self.id, None)


class _MockCollection:
    def __init__(self, db: "_MockFirestoreClient", name: str) -> None:
        self._db = db
        self._name = name

    def document(self, doc_id: str) -> _MockDocRef:
        return _MockDocRef(self._db, self._name, doc_id)

    def where(self, field: str, op: str, value: Any) -> "_MockQuery":
        return _MockQuery(self._db, self._name, field, op, value)


class _MockQuery:
    def __init__(self, db: "_MockFirestoreClient", name: str, field: str, op: str, value: Any) -> None:
        self._db = db
        self._name = name
        self._field = field
        self._op = op
        self._value = value

    def stream(self) -> list[_MockSnapshot]:
        col = self._db.data.setdefault(self._name, {})
        results: list[_MockSnapshot] = []
        for doc_id, doc_data in list(col.items()):
            if self._op == "==" and doc_data.get(self._field) == self._value:
                results.append(_MockSnapshot(_MockDocRef(self._db, self._name, doc_id), doc_data))
        return results


class _MockTransaction:
    def __init__(self, db: "_MockFirestoreClient") -> None:
        self._db = db
        self._ops: list[tuple[str, _MockDocRef, dict[str, Any] | None]] = []
        self.rolled_back = False

    def _clean_up(self) -> None:
        self._ops.clear()

    def _begin(self) -> None:
        self._ops.clear()

    def set(self, doc_ref: _MockDocRef, data: dict[str, Any]) -> None:
        self._ops.append(("set", doc_ref, dict(data)))

    def delete(self, doc_ref: _MockDocRef) -> None:
        self._ops.append(("delete", doc_ref, None))

    def _commit(self) -> None:
        if self._db.abort_failures_remaining > 0:
            self._db.abort_failures_remaining -= 1
            raise _AbortedError("Simulated Firestore optimistic concurrency conflict")
        if self._db.raise_timeout:
            raise _DeadlineExceededError("Simulated Firestore deadline exceeded")
        for op, ref, payload in self._ops:
            col = self._db.data.setdefault(ref._collection, {})
            if op == "set" and payload is not None:
                col[ref.id] = payload
            elif op == "delete":
                col.pop(ref.id, None)

    def _rollback(self) -> None:
        self.rolled_back = True
        self._ops.clear()


class _MockFirestoreClient:
    def __init__(self, abort_failures_remaining: int = 0, raise_timeout: bool = False) -> None:
        self.data: dict[str, dict[str, dict[str, Any]]] = {}
        self.abort_failures_remaining = abort_failures_remaining
        self.raise_timeout = raise_timeout

    def collection(self, name: str) -> _MockCollection:
        return _MockCollection(self, name)

    def transaction(self) -> _MockTransaction:
        return _MockTransaction(self)


class PersistentStorageTests(unittest.TestCase):
    def test_firestore_transaction_retry_on_aborted_and_fail_closed_on_exhaustion_or_timeout(self) -> None:
        # 2 transient Aborted conflicts within max_attempts=5 -> retries and succeeds cleanly
        client_recover = _MockFirestoreClient(abort_failures_remaining=2)
        store = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779",
            max_transaction_attempts=5,
            client=client_recover,
        )
        self.assertTrue(store.is_ready()[0])

        res = store.check_and_increment_rate_limit("user", "uid-retry", limit=5, window_seconds=60, now_seconds=1000.0)
        self.assertTrue(res.allowed)
        self.assertEqual(client_recover.abort_failures_remaining, 0)

        # Exhausted contention conflicts -> 503 STORAGE_UNAVAILABLE
        client_exhausted = _MockFirestoreClient(abort_failures_remaining=10)
        exhausted_store = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779",
            max_transaction_attempts=3,
            client=client_exhausted,
        )
        with self.assertRaises(StorageUnavailableError) as ctx_aborted:
            exhausted_store.check_and_increment_rate_limit("user", "uid-busy", limit=5, window_seconds=60, now_seconds=1000.0)
        self.assertEqual(ctx_aborted.exception.status_code, 503)
        self.assertEqual(ctx_aborted.exception.code, "STORAGE_UNAVAILABLE")

        # DeadlineExceeded timeout -> 503 STORAGE_UNAVAILABLE
        client_timeout = _MockFirestoreClient(raise_timeout=True)
        timeout_store = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779",
            client=client_timeout,
        )
        with self.assertRaises(StorageUnavailableError) as ctx_timeout:
            timeout_store.assert_and_bind_owner("conv-timeout", "uid-a")
        self.assertEqual(ctx_timeout.exception.status_code, 503)

        # Uninitialized Firestore (client=None) -> not ready & fails closed 503
        broken_store = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="db",
            client=None,
        )
        broken_store._client = None
        broken_store._sdk_error = "Simulated ADC failure"
        self.assertFalse(broken_store.is_ready()[0])
        with self.assertRaises(StorageUnavailableError):
            broken_store.assert_and_bind_owner("conv-1", "uid-1")

    def test_utc_midnight_leap_year_and_year_rollover_on_sqlite_and_firestore(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "rollover.sqlite3")
            sqlite_core = SqliteSharedSecurityStorage(db_path=db_path)
            firestore_core = FirestoreSecurityStorage(
                project_id="gen-lang-client-0148336519",
                database_id="db",
                client=_MockFirestoreClient(),
            )
            try:
                for label, begin_fn, commit_fn in (
                    (
                        "sqlite",
                        lambda uid, rid, dt: sqlite_core.begin_or_replay_quota(uid, rid, 1, 3, 100, 300, dt),
                        lambda uid, rid, tok, dt: sqlite_core.commit_quota_success(uid, rid, "stub", tok, {"ok": True}, dt),
                    ),
                    (
                        "firestore",
                        lambda uid, rid, dt: firestore_core.begin_or_replay_quota(uid, rid, 1, 3, 100, 300, dt),
                        lambda uid, rid, tok, dt: firestore_core.commit_quota_success(uid, rid, "stub", tok, {"ok": True}, dt),
                    ),
                ):
                    with self.subTest(backend=label):
                        uid = "uid-rollover"
                        t_feb28 = datetime(2024, 2, 28, 23, 59, 59, tzinfo=timezone.utc)
                        t_feb29 = datetime(2024, 2, 29, 0, 0, 1, tzinfo=timezone.utc)
                        t_mar01 = datetime(2024, 3, 1, 0, 0, 1, tzinfo=timezone.utc)
                        t_dec31 = datetime(2024, 12, 31, 23, 59, 59, tzinfo=timezone.utc)
                        t_jan01 = datetime(2025, 1, 1, 0, 0, 1, tzinfo=timezone.utc)

                        # Day 1: 2024-02-28 (daily limit=1 reached, monthly=1/3)
                        o1 = begin_fn(uid, "r-feb28", t_feb28)
                        self.assertEqual(o1.date_key, "2024-02-28")
                        commit_fn(uid, "r-feb28", 20, t_feb28)
                        with self.assertRaises(QuotaExceededError):
                            begin_fn(uid, "r-feb28-extra", t_feb28)

                        # Leap day 2024-02-29 resets daily, keeps same 2024-02 monthly!
                        o2 = begin_fn(uid, "r-feb29", t_feb29)
                        self.assertEqual(o2.date_key, "2024-02-29")
                        self.assertEqual(o2.month_key, "2024-02")
                        commit_fn(uid, "r-feb29", 20, t_feb29)

                        # Month boundary 2024-03-01 resets daily AND monthly
                        o3 = begin_fn(uid, "r-mar01", t_mar01)
                        self.assertEqual(o3.date_key, "2024-03-01")
                        self.assertEqual(o3.month_key, "2024-03")
                        commit_fn(uid, "r-mar01", 20, t_mar01)

                        # Year boundary 2024-12-31 -> 2025-01-01
                        o4 = begin_fn(uid, "r-dec31", t_dec31)
                        self.assertEqual(o4.month_key, "2024-12")
                        commit_fn(uid, "r-dec31", 10, t_dec31)

                        o5 = begin_fn(uid, "r-jan01", t_jan01)
                        self.assertEqual(o5.date_key, "2025-01-01")
                        self.assertEqual(o5.month_key, "2025-01")
            finally:
                sqlite_core.close()

    def test_idempotency_replay_conflict_failure_recovery_and_account_deletion(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "idem.sqlite3")
            bundle = build_sqlite_storage_bundle(db_path=db_path)
            stub = StubProviderAdapter(report_tokens=True)
            disp = build_dispatcher(
                settings=test_settings(
                    storage_backend="sqlite",
                    sqlite_db_path=db_path,
                    daily_user_request_limit=2,
                ),
                token_verifier=make_test_verifier(),
                app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
                adapters=[stub],
                storage=bundle,
            )
            try:
                alice_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice")
                bob_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-bob")
                headers_a = {"Authorization": f"Bearer {alice_tok}", "X-Firebase-AppCheck": "valid-ac"}
                headers_b = {"Authorization": f"Bearer {bob_tok}", "X-Firebase-AppCheck": "valid-ac"}

                # First call succeeds and caches response for request_id='req-idem-1'
                r1 = disp.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/conversations/generate",
                        headers=headers_a,
                        body=valid_generate_payload(conversation_id="c-idem", request_id="req-idem-1", message="First message"),
                    )
                )
                self.assertEqual(r1.status_code, 200)
                self.assertEqual(len(stub.calls), 1)

                # Replay with identical request_id returns cached response without invoking provider or incrementing usage!
                r1_replay = disp.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/conversations/generate",
                        headers=headers_a,
                        body=valid_generate_payload(conversation_id="c-idem", request_id="req-idem-1", message="First message"),
                    )
                )
                self.assertEqual(r1_replay.status_code, 200)
                self.assertEqual(json.loads(r1_replay.body), json.loads(r1.body))
                self.assertEqual(len(stub.calls), 1)

                usage = disp.handle(HttpRequest(method="GET", path="/v1/usage", headers=headers_a))
                self.assertEqual(json.loads(usage.body)["daily_requests"], 1)

                # In-flight duplicate request_id directly on storage -> 409 CONFLICT
                now_dt = datetime.now(timezone.utc)
                bundle.usage_quota_store.begin_or_replay("uid-alice", "req-inflight", 10, 10, 1000, 1000, now_dt)
                with self.assertRaises(ConflictError) as conflict_ctx:
                    bundle.usage_quota_store.begin_or_replay("uid-alice", "req-inflight", 10, 10, 1000, 1000, now_dt)
                self.assertEqual(conflict_ctx.exception.code, "DUPLICATE_REQUEST_IN_FLIGHT")

                # Failure clears in_flight idempotency marker so request_id can be retried
                bundle.usage_quota_store.record_failure("uid-alice", "req-inflight", "stub_ai", "TRANSIENT", 12, now_dt)
                re_begin = bundle.usage_quota_store.begin_or_replay("uid-alice", "req-inflight", 10, 10, 1000, 1000, now_dt)
                self.assertFalse(re_begin.is_duplicate_completed)

                # Ownership boundary never reveals existence or UIDs
                bob_res = disp.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/conversations/generate",
                        headers=headers_b,
                        body=valid_generate_payload(conversation_id="c-idem", request_id="req-bob-1"),
                    )
                )
                self.assertEqual(bob_res.status_code, 403)
                self.assertNotIn("uid-alice", bob_res.body.decode("utf-8"))

                # Alice deletes her own security data; Bob creates his own record untouched
                bob_own = disp.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/conversations/generate",
                        headers=headers_b,
                        body=valid_generate_payload(conversation_id="c-bob", request_id="req-bob-2"),
                    )
                )
                self.assertEqual(bob_own.status_code, 200)

                del_res = disp.handle(
                    HttpRequest(method="DELETE", path="/v1/account/security-data", headers=headers_a)
                )
                self.assertEqual(del_res.status_code, 200)
                del_json = json.loads(del_res.body)["deleted"]
                self.assertGreaterEqual(del_json["usage_records_deleted"], 1)
                self.assertGreaterEqual(del_json["ownership_records_deleted"], 1)

                # Alice's usage now zero; Bob's usage still intact
                alice_after = json.loads(disp.handle(HttpRequest(method="GET", path="/v1/usage", headers=headers_a)).body)
                bob_after = json.loads(disp.handle(HttpRequest(method="GET", path="/v1/usage", headers=headers_b)).body)
                self.assertEqual(alice_after["daily_requests"], 0)
                self.assertGreaterEqual(bob_after["daily_requests"], 1)
            finally:
                disp.shutdown(wait=False)

    def test_production_fail_closed_policy_matrix_and_sqlite_unready(self) -> None:
        mock_client = _MockFirestoreClient()
        invalid_prod_configs = [
            ("memory_storage", dict(storage_backend="memory")),
            ("sqlite_storage", dict(storage_backend="sqlite")),
            ("optional_app_check", dict(storage_backend="firestore", app_check_enforcement="optional")),
            ("disabled_app_check", dict(storage_backend="firestore", app_check_enforcement="disabled")),
            ("https_disabled", dict(storage_backend="firestore", require_https=False)),
            ("revoked_check_off", dict(storage_backend="firestore", firebase_auth_check_revoked=False)),
            ("wildcard_cors", dict(storage_backend="firestore", cors_allowed_origins=("*",))),
        ]
        for label, overrides in invalid_prod_configs:
            with self.subTest(case=label):
                bundle = (
                    build_firestore_storage_bundle("gen-lang-client-0148336519", "db", client=mock_client)
                    if overrides.get("storage_backend") == "firestore"
                    else None
                )
                cfg_kwargs = {
                    "environment": "production",
                    "require_https": True,
                    "trust_proxy_headers": True,
                    "app_check_enforcement": "required",
                    "firebase_auth_check_revoked": True,
                }
                cfg_kwargs.update(overrides)
                disp = build_dispatcher(
                    settings=test_settings(**cfg_kwargs),
                    token_verifier=make_test_verifier(),
                    app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
                    adapters=[StubProviderAdapter()],
                    storage=bundle,
                )
                try:
                    ready = disp.handle(
                        HttpRequest(method="GET", path="/ready", headers={"X-Forwarded-Proto": "https"})
                    )
                    self.assertEqual(ready.status_code, 503)
                    self.assertFalse(json.loads(ready.body)["ready"])

                    tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-prod")
                    api = disp.handle(
                        HttpRequest(
                            method="GET",
                            path="/v1/providers",
                            headers={
                                "Authorization": f"Bearer {tok}",
                                "X-Firebase-AppCheck": "valid-ac",
                                "X-Forwarded-Proto": "https",
                            },
                        )
                    )
                    self.assertEqual(api.status_code, 503)
                    self.assertEqual(json.loads(api.body)["error"]["code"], "PRODUCTION_SECURITY_NOT_READY")
                finally:
                    disp.shutdown(wait=False)

        # Valid complete production setup succeeds cleanly
        good_bundle = build_firestore_storage_bundle("gen-lang-client-0148336519", "db", client=mock_client)
        good_disp = build_dispatcher(
            settings=test_settings(
                environment="production",
                require_https=True,
                trust_proxy_headers=True,
                storage_backend="firestore",
                app_check_enforcement="required",
                firebase_auth_check_revoked=True,
            ),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[StubProviderAdapter()],
            storage=good_bundle,
        )
        try:
            ready_ok = good_disp.handle(HttpRequest(method="GET", path="/ready", headers={"X-Forwarded-Proto": "https"}))
            self.assertEqual(ready_ok.status_code, 200)
            rj = json.loads(ready_ok.body)
            self.assertTrue(rj["ready"])
            self.assertEqual(rj["checks"]["storage"]["mode"], "firestore")
            self.assertTrue(rj["checks"]["storage"]["production_approved"])
            self.assertTrue(rj["checks"]["production_policy"]["ready"])
        finally:
            good_disp.shutdown(wait=False)

        # Missing sqlite path -> unready & fail closed 503
        unready_sqlite = build_sqlite_storage_bundle(db_path="")
        self.assertFalse(unready_sqlite.is_ready()[0])
        with self.assertRaises(StorageUnavailableError):
            unready_sqlite.rate_limit_store.check_and_increment("ip", "1.2.3.4", 5, 60, 100.0)


if __name__ == "__main__":
    unittest.main()
