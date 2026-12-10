from __future__ import annotations

import hashlib
import json
import sqlite3
import threading
from typing import Any

from app.core.errors import StorageUnavailableError
from app.evaluation.history import EvaluationHistoryStore, run_from_dict
from app.evaluation.models import ApprovalRecord, EvaluationRun
from app.evaluation.policy import EvaluationPolicyStore


def _hash_key(raw: str) -> str:
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def _approval_from_dict(data: dict[str, Any]) -> ApprovalRecord:
    return ApprovalRecord(
        approval_id=data["approval_id"],
        owner_uid=data["owner_uid"],
        approver_uid=data["approver_uid"],
        human_approved=bool(data["human_approved"]),
        target_provider=data["target_provider"],
        target_model=data["target_model"],
        prompt_version=data["prompt_version"],
        run_id=data["run_id"],
        justification=data["justification"],
        created_at_ms=int(data["created_at_ms"]),
        status=data["status"],
    )


class InMemoryEvaluationStore(EvaluationHistoryStore, EvaluationPolicyStore):
    """Development/test-only in-memory storage for owner-scoped evaluation runs and approvals."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._runs: dict[str, list[EvaluationRun]] = {}
        self._approvals: dict[str, list[ApprovalRecord]] = {}

    def save_run(self, run: EvaluationRun) -> None:
        with self._lock:
            bucket = self._runs.setdefault(run.owner_uid, [])
            bucket.append(run)

    def get_run(self, owner_uid: str, run_id: str) -> EvaluationRun | None:
        with self._lock:
            for item in self._runs.get(owner_uid, ()):
                if item.run_id == run_id:
                    return item
        return None

    def list_runs(self, owner_uid: str, limit: int = 25) -> list[EvaluationRun]:
        with self._lock:
            items = list(self._runs.get(owner_uid, ()))
        items.sort(key=lambda r: r.created_at_ms, reverse=True)
        return items[:limit]

    def delete_user_runs(self, owner_uid: str) -> int:
        with self._lock:
            removed = len(self._runs.pop(owner_uid, []))
            return removed

    def save_approval(self, record: ApprovalRecord) -> None:
        with self._lock:
            bucket = self._approvals.setdefault(record.owner_uid, [])
            bucket.append(record)

    def list_approvals(self, owner_uid: str) -> list[ApprovalRecord]:
        with self._lock:
            items = list(self._approvals.get(owner_uid, ()))
        items.sort(key=lambda a: a.created_at_ms, reverse=True)
        return items

    def delete_approvals(self, owner_uid: str) -> int:
        with self._lock:
            return len(self._approvals.pop(owner_uid, []))


class SqliteEvaluationStore(EvaluationHistoryStore, EvaluationPolicyStore):
    """
    WAL SQLite transactional store for owner-scoped evaluation runs and approvals.
    Shares the exact database file cleanly alongside `SqliteSharedSecurityStorage`.
    """

    def __init__(self, core: Any) -> None:
        self._core = core
        self._tables_ready = False
        if getattr(self._core, "_init_error", None) is None:
            self._ensure_tables()

    def _ensure_tables(self) -> None:
        if self._tables_ready:
            return
        try:
            conn: sqlite3.Connection = self._core._connect()  # noqa: SLF001
            try:
                conn.executescript(
                    """
                    CREATE TABLE IF NOT EXISTS eval_runs (
                        run_id TEXT PRIMARY KEY,
                        owner_uid TEXT NOT NULL,
                        created_at_ms INTEGER NOT NULL,
                        payload_json TEXT NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS idx_eval_runs_owner ON eval_runs(owner_uid, created_at_ms DESC);
                    CREATE TABLE IF NOT EXISTS eval_approvals (
                        approval_id TEXT PRIMARY KEY,
                        owner_uid TEXT NOT NULL,
                        created_at_ms INTEGER NOT NULL,
                        payload_json TEXT NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS idx_eval_approvals_owner ON eval_approvals(owner_uid, created_at_ms DESC);
                    """
                )
                conn.commit()
                self._tables_ready = True
            finally:
                conn.close()
        except StorageUnavailableError:
            raise
        except Exception as exc:
            raise StorageUnavailableError("Unable to initialize SQLite evaluation tables.", retryable=True) from exc

    def save_run(self, run: EvaluationRun) -> None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO eval_runs(run_id, owner_uid, created_at_ms, payload_json)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(run_id) DO UPDATE SET payload_json = excluded.payload_json;
                """,
                (run.run_id, run.owner_uid, run.created_at_ms, json.dumps(run.to_dict())),
            )
            conn.execute("COMMIT;")
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Unable to save evaluation run.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def get_run(self, owner_uid: str, run_id: str) -> EvaluationRun | None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            row = conn.execute(
                "SELECT payload_json FROM eval_runs WHERE run_id = ? AND owner_uid = ?;",
                (run_id, owner_uid),
            ).fetchone()
            return run_from_dict(json.loads(row[0])) if row else None
        except Exception as exc:
            raise StorageUnavailableError("Unable to read evaluation run.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def list_runs(self, owner_uid: str, limit: int = 25) -> list[EvaluationRun]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            rows = conn.execute(
                "SELECT payload_json FROM eval_runs WHERE owner_uid = ? ORDER BY created_at_ms DESC LIMIT ?;",
                (owner_uid, int(limit)),
            ).fetchall()
            return [run_from_dict(json.loads(r[0])) for r in rows]
        except Exception as exc:
            raise StorageUnavailableError("Unable to list evaluation runs.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def delete_user_runs(self, owner_uid: str) -> int:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute("DELETE FROM eval_runs WHERE owner_uid = ?;", (owner_uid,))
            deleted = max(0, cur.rowcount)
            conn.execute("COMMIT;")
            return deleted
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Unable to delete evaluation runs.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def save_approval(self, record: ApprovalRecord) -> None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                "INSERT INTO eval_approvals(approval_id, owner_uid, created_at_ms, payload_json) VALUES (?, ?, ?, ?);",
                (record.approval_id, record.owner_uid, record.created_at_ms, json.dumps(record.to_dict())),
            )
            conn.execute("COMMIT;")
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Unable to save approval record.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def list_approvals(self, owner_uid: str) -> list[ApprovalRecord]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            rows = conn.execute(
                "SELECT payload_json FROM eval_approvals WHERE owner_uid = ? ORDER BY created_at_ms DESC LIMIT 50;",
                (owner_uid,),
            ).fetchall()
            return [_approval_from_dict(json.loads(r[0])) for r in rows]
        except Exception as exc:
            raise StorageUnavailableError("Unable to list approval records.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def delete_approvals(self, owner_uid: str) -> int:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute("DELETE FROM eval_approvals WHERE owner_uid = ?;", (owner_uid,))
            deleted = max(0, cur.rowcount)
            conn.execute("COMMIT;")
            return deleted
        except Exception as exc:
            if conn is not None:
                try:
                    conn.execute("ROLLBACK;")
                except Exception:
                    pass
            raise StorageUnavailableError("Unable to delete approval records.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()


class FirestoreEvaluationStore(EvaluationHistoryStore, EvaluationPolicyStore):
    """
    Distributed Firestore persistence for Phase 31 evaluation runs & approvals under
    server-only collections `_yuzin_backend_eval_runs` and `_yuzin_backend_eval_approvals`.
    """

    def __init__(self, core: Any) -> None:
        self._core = core

    def save_run(self, run: EvaluationRun) -> None:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(run.owner_uid)
        doc_ref = db.collection("_yuzin_backend_eval_runs").document(_hash_key(f"{run.owner_uid}:{run.run_id}"))
        payload = run.to_dict()
        payload["uid_hash"] = uid_hash
        try:
            doc_ref.set(payload)
        except Exception as exc:
            raise StorageUnavailableError("Unable to persist Firestore evaluation run.", retryable=True) from exc

    def get_run(self, owner_uid: str, run_id: str) -> EvaluationRun | None:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        try:
            snap = db.collection("_yuzin_backend_eval_runs").document(_hash_key(f"{owner_uid}:{run_id}")).get()
            if not snap.exists:
                return None
            data = snap.to_dict() or {}
            if data.get("uid_hash") != uid_hash:
                return None
            return run_from_dict(data)
        except Exception as exc:
            raise StorageUnavailableError("Unable to read Firestore evaluation run.", retryable=True) from exc

    def list_runs(self, owner_uid: str, limit: int = 25) -> list[EvaluationRun]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        try:
            snaps = db.collection("_yuzin_backend_eval_runs").where("uid_hash", "==", uid_hash).stream()
            runs = [run_from_dict(s.to_dict() or {}) for s in snaps]
            runs.sort(key=lambda r: r.created_at_ms, reverse=True)
            return runs[:limit]
        except Exception as exc:
            raise StorageUnavailableError("Unable to list Firestore evaluation runs.", retryable=True) from exc

    def delete_user_runs(self, owner_uid: str) -> int:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        deleted = 0
        try:
            for snap in db.collection("_yuzin_backend_eval_runs").where("uid_hash", "==", uid_hash).stream():
                snap.reference.delete()
                deleted += 1
            return deleted
        except Exception as exc:
            raise StorageUnavailableError("Unable to delete Firestore evaluation runs.", retryable=True) from exc

    def save_approval(self, record: ApprovalRecord) -> None:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(record.owner_uid)
        payload = record.to_dict()
        payload["uid_hash"] = uid_hash
        try:
            db.collection("_yuzin_backend_eval_approvals").document(record.approval_id).set(payload)
        except Exception as exc:
            raise StorageUnavailableError("Unable to persist Firestore approval record.", retryable=True) from exc

    def list_approvals(self, owner_uid: str) -> list[ApprovalRecord]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        try:
            snaps = db.collection("_yuzin_backend_eval_approvals").where("uid_hash", "==", uid_hash).stream()
            items = [_approval_from_dict(s.to_dict() or {}) for s in snaps]
            items.sort(key=lambda a: a.created_at_ms, reverse=True)
            return items
        except Exception as exc:
            raise StorageUnavailableError("Unable to list Firestore approval records.", retryable=True) from exc

    def delete_approvals(self, owner_uid: str) -> int:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        deleted = 0
        try:
            for snap in db.collection("_yuzin_backend_eval_approvals").where("uid_hash", "==", uid_hash).stream():
                snap.reference.delete()
                deleted += 1
            return deleted
        except Exception as exc:
            raise StorageUnavailableError("Unable to delete Firestore approval records.", retryable=True) from exc
