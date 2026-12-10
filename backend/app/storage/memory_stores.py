from __future__ import annotations

import hashlib
import json
import sqlite3
import threading
from typing import Any

from app.core.errors import StorageUnavailableError
from app.memory.models import (
    MemoryAuditEvent,
    MemoryCandidate,
    MemoryConflict,
    MemoryLifecycleState,
    MemoryRecord,
    MemorySettings,
)


def _hash_key(raw: str) -> str:
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


class InMemoryMemoryStore:
    """Development/test-only in-memory Memory Intelligence store."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._settings: dict[str, MemorySettings] = {}
        self._memories: dict[tuple[str, str], MemoryRecord] = {}
        self._candidates: dict[tuple[str, str], MemoryCandidate] = {}
        self._conflicts: dict[tuple[str, str], MemoryConflict] = {}
        self._audits: dict[str, list[MemoryAuditEvent]] = {}
        self._idempotency: dict[tuple[str, str], MemoryRecord] = {}

    def get_settings(self, owner_uid: str) -> MemorySettings | None:
        with self._lock:
            return self._settings.get(owner_uid)

    def save_settings(self, settings: MemorySettings) -> None:
        with self._lock:
            self._settings[settings.owner_uid] = settings

    def save_memory(self, record: MemoryRecord) -> None:
        with self._lock:
            self._memories[(record.owner_uid, record.memory_id)] = record

    def get_memory(self, owner_uid: str, memory_id: str) -> MemoryRecord | None:
        with self._lock:
            return self._memories.get((owner_uid, memory_id))

    def list_memories(self, owner_uid: str, *, include_inactive: bool = False) -> list[MemoryRecord]:
        with self._lock:
            items = [r for (uid, _mid), r in self._memories.items() if uid == owner_uid]
        if not include_inactive:
            items = [r for r in items if r.lifecycle_state == MemoryLifecycleState.ACTIVE]
        return items

    def delete_memory(self, owner_uid: str, memory_id: str) -> bool:
        with self._lock:
            return self._memories.pop((owner_uid, memory_id), None) is not None

    def save_candidate(self, candidate: MemoryCandidate) -> None:
        with self._lock:
            self._candidates[(candidate.owner_uid, candidate.candidate_id)] = candidate

    def get_candidate(self, owner_uid: str, candidate_id: str) -> MemoryCandidate | None:
        with self._lock:
            return self._candidates.get((owner_uid, candidate_id))

    def list_candidates(self, owner_uid: str) -> list[MemoryCandidate]:
        with self._lock:
            return [c for (uid, _cid), c in self._candidates.items() if uid == owner_uid]

    def delete_candidate(self, owner_uid: str, candidate_id: str) -> bool:
        with self._lock:
            return self._candidates.pop((owner_uid, candidate_id), None) is not None

    def save_conflict(self, conflict: MemoryConflict) -> None:
        with self._lock:
            self._conflicts[(conflict.owner_uid, conflict.conflict_id)] = conflict

    def list_conflicts(self, owner_uid: str) -> list[MemoryConflict]:
        with self._lock:
            return [c for (uid, _cid), c in self._conflicts.items() if uid == owner_uid]

    def append_audit(self, event: MemoryAuditEvent) -> None:
        with self._lock:
            bucket = self._audits.setdefault(event.owner_uid, [])
            bucket.append(event)
            if len(bucket) > 200:
                del bucket[: len(bucket) - 200]

    def list_audits(self, owner_uid: str) -> list[MemoryAuditEvent]:
        with self._lock:
            return list(self._audits.get(owner_uid, []))

    def get_idempotency(self, owner_uid: str, key: str) -> MemoryRecord | None:
        with self._lock:
            return self._idempotency.get((owner_uid, key))

    def save_idempotency(self, owner_uid: str, key: str, record: MemoryRecord) -> None:
        with self._lock:
            self._idempotency[(owner_uid, key)] = record

    def delete_user_memories(self, owner_uid: str) -> dict[str, int]:
        with self._lock:
            m_keys = [k for k in self._memories if k[0] == owner_uid]
            for k in m_keys:
                del self._memories[k]
            c_keys = [k for k in self._candidates if k[0] == owner_uid]
            for k in c_keys:
                del self._candidates[k]
            f_keys = [k for k in self._conflicts if k[0] == owner_uid]
            for k in f_keys:
                del self._conflicts[k]
            i_keys = [k for k in self._idempotency if k[0] == owner_uid]
            for k in i_keys:
                del self._idempotency[k]
            self._settings.pop(owner_uid, None)
            self._audits.pop(owner_uid, None)
            return {
                "memories_deleted": len(m_keys),
                "candidates_deleted": len(c_keys),
                "conflicts_deleted": len(f_keys),
            }


class SqliteMemoryStore:
    """WAL-mode SQLite transactional store for Phase 33 Memory Intelligence."""

    def __init__(self, core: Any) -> None:
        self._core = core
        self._tables_ready = False
        if getattr(self._core, "_init_error", None) is None:
            self._ensure_tables()

    def _ensure_tables(self) -> None:
        if self._tables_ready:
            return
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS memory_settings (
                    owner_uid TEXT PRIMARY KEY,
                    payload_json TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS memory_records (
                    owner_uid TEXT NOT NULL,
                    memory_id TEXT NOT NULL,
                    lifecycle_state TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    PRIMARY KEY (owner_uid, memory_id)
                );
                CREATE TABLE IF NOT EXISTS memory_candidates (
                    owner_uid TEXT NOT NULL,
                    candidate_id TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    PRIMARY KEY (owner_uid, candidate_id)
                );
                CREATE TABLE IF NOT EXISTS memory_conflicts (
                    owner_uid TEXT NOT NULL,
                    conflict_id TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    PRIMARY KEY (owner_uid, conflict_id)
                );
                CREATE TABLE IF NOT EXISTS memory_audits (
                    owner_uid TEXT NOT NULL,
                    event_id TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    payload_json TEXT NOT NULL,
                    PRIMARY KEY (owner_uid, event_id)
                );
                CREATE TABLE IF NOT EXISTS memory_idempotency (
                    owner_uid TEXT NOT NULL,
                    idem_key TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    PRIMARY KEY (owner_uid, idem_key)
                );
                """
            )
            conn.commit()
            self._tables_ready = True
        except StorageUnavailableError:
            raise
        except Exception as exc:
            raise StorageUnavailableError("Unable to initialize SQLite memory tables.", retryable=True) from exc
        finally:
            if conn is not None:
                conn.close()

    def _connect(self) -> sqlite3.Connection:
        self._ensure_tables()
        return self._core._connect()

    def get_settings(self, owner_uid: str) -> MemorySettings | None:
        conn = self._connect()
        try:
            row = conn.execute(
                "SELECT payload_json FROM memory_settings WHERE owner_uid = ?;", (owner_uid,)
            ).fetchone()
            return MemorySettings.from_dict(json.loads(row[0])) if row else None
        finally:
            conn.close()

    def save_settings(self, settings: MemorySettings) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO memory_settings(owner_uid, payload_json) VALUES(?, ?)
                ON CONFLICT(owner_uid) DO UPDATE SET payload_json = excluded.payload_json;
                """,
                (settings.owner_uid, json.dumps(settings.to_dict(), separators=(",", ":"))),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def save_memory(self, record: MemoryRecord) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO memory_records(owner_uid, memory_id, lifecycle_state, payload_json)
                VALUES(?, ?, ?, ?)
                ON CONFLICT(owner_uid, memory_id) DO UPDATE SET
                    lifecycle_state = excluded.lifecycle_state,
                    payload_json = excluded.payload_json;
                """,
                (
                    record.owner_uid,
                    record.memory_id,
                    record.lifecycle_state.value,
                    json.dumps(record.to_dict(), separators=(",", ":")),
                ),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def get_memory(self, owner_uid: str, memory_id: str) -> MemoryRecord | None:
        conn = self._connect()
        try:
            row = conn.execute(
                "SELECT payload_json FROM memory_records WHERE owner_uid = ? AND memory_id = ?;",
                (owner_uid, memory_id),
            ).fetchone()
            return MemoryRecord.from_dict(json.loads(row[0])) if row else None
        finally:
            conn.close()

    def list_memories(self, owner_uid: str, *, include_inactive: bool = False) -> list[MemoryRecord]:
        conn = self._connect()
        try:
            if include_inactive:
                rows = conn.execute(
                    "SELECT payload_json FROM memory_records WHERE owner_uid = ?;", (owner_uid,)
                ).fetchall()
            else:
                rows = conn.execute(
                    "SELECT payload_json FROM memory_records WHERE owner_uid = ? AND lifecycle_state = ?;",
                    (owner_uid, MemoryLifecycleState.ACTIVE.value),
                ).fetchall()
            return [MemoryRecord.from_dict(json.loads(r[0])) for r in rows]
        finally:
            conn.close()

    def delete_memory(self, owner_uid: str, memory_id: str) -> bool:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute(
                "DELETE FROM memory_records WHERE owner_uid = ? AND memory_id = ?;",
                (owner_uid, memory_id),
            )
            conn.execute("COMMIT;")
            return cur.rowcount > 0
        finally:
            conn.close()

    def save_candidate(self, candidate: MemoryCandidate) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO memory_candidates(owner_uid, candidate_id, payload_json)
                VALUES(?, ?, ?)
                ON CONFLICT(owner_uid, candidate_id) DO UPDATE SET payload_json = excluded.payload_json;
                """,
                (candidate.owner_uid, candidate.candidate_id, json.dumps(candidate.to_dict(), separators=(",", ":"))),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def get_candidate(self, owner_uid: str, candidate_id: str) -> MemoryCandidate | None:
        conn = self._connect()
        try:
            row = conn.execute(
                "SELECT payload_json FROM memory_candidates WHERE owner_uid = ? AND candidate_id = ?;",
                (owner_uid, candidate_id),
            ).fetchone()
            return MemoryCandidate.from_dict(json.loads(row[0])) if row else None
        finally:
            conn.close()

    def list_candidates(self, owner_uid: str) -> list[MemoryCandidate]:
        conn = self._connect()
        try:
            rows = conn.execute(
                "SELECT payload_json FROM memory_candidates WHERE owner_uid = ?;", (owner_uid,)
            ).fetchall()
            return [MemoryCandidate.from_dict(json.loads(r[0])) for r in rows]
        finally:
            conn.close()

    def delete_candidate(self, owner_uid: str, candidate_id: str) -> bool:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute(
                "DELETE FROM memory_candidates WHERE owner_uid = ? AND candidate_id = ?;",
                (owner_uid, candidate_id),
            )
            conn.execute("COMMIT;")
            return cur.rowcount > 0
        finally:
            conn.close()

    def save_conflict(self, conflict: MemoryConflict) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO memory_conflicts(owner_uid, conflict_id, payload_json)
                VALUES(?, ?, ?)
                ON CONFLICT(owner_uid, conflict_id) DO UPDATE SET payload_json = excluded.payload_json;
                """,
                (conflict.owner_uid, conflict.conflict_id, json.dumps(conflict.to_dict(), separators=(",", ":"))),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def list_conflicts(self, owner_uid: str) -> list[MemoryConflict]:
        conn = self._connect()
        try:
            rows = conn.execute(
                "SELECT payload_json FROM memory_conflicts WHERE owner_uid = ?;", (owner_uid,)
            ).fetchall()
            return [MemoryConflict.from_dict(json.loads(r[0])) for r in rows]
        finally:
            conn.close()

    def append_audit(self, event: MemoryAuditEvent) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT OR REPLACE INTO memory_audits(owner_uid, event_id, created_at_ms, payload_json)
                VALUES(?, ?, ?, ?);
                """,
                (event.owner_uid, event.event_id, event.created_at_ms, json.dumps(event.to_dict(), separators=(",", ":"))),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def list_audits(self, owner_uid: str) -> list[MemoryAuditEvent]:
        conn = self._connect()
        try:
            rows = conn.execute(
                "SELECT payload_json FROM memory_audits WHERE owner_uid = ? ORDER BY created_at_ms DESC LIMIT 100;",
                (owner_uid,),
            ).fetchall()
            return [MemoryAuditEvent.from_dict(json.loads(r[0])) for r in rows]
        finally:
            conn.close()

    def get_idempotency(self, owner_uid: str, key: str) -> MemoryRecord | None:
        conn = self._connect()
        try:
            row = conn.execute(
                "SELECT payload_json FROM memory_idempotency WHERE owner_uid = ? AND idem_key = ?;",
                (owner_uid, key),
            ).fetchone()
            return MemoryRecord.from_dict(json.loads(row[0])) if row else None
        finally:
            conn.close()

    def save_idempotency(self, owner_uid: str, key: str, record: MemoryRecord) -> None:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                "INSERT OR REPLACE INTO memory_idempotency(owner_uid, idem_key, payload_json) VALUES(?, ?, ?);",
                (owner_uid, key, json.dumps(record.to_dict(), separators=(",", ":"))),
            )
            conn.execute("COMMIT;")
        finally:
            conn.close()

    def delete_user_memories(self, owner_uid: str) -> dict[str, int]:
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE;")
            m = conn.execute("DELETE FROM memory_records WHERE owner_uid = ?;", (owner_uid,)).rowcount
            c = conn.execute("DELETE FROM memory_candidates WHERE owner_uid = ?;", (owner_uid,)).rowcount
            f = conn.execute("DELETE FROM memory_conflicts WHERE owner_uid = ?;", (owner_uid,)).rowcount
            conn.execute("DELETE FROM memory_settings WHERE owner_uid = ?;", (owner_uid,))
            conn.execute("DELETE FROM memory_audits WHERE owner_uid = ?;", (owner_uid,))
            conn.execute("DELETE FROM memory_idempotency WHERE owner_uid = ?;", (owner_uid,))
            conn.execute("COMMIT;")
            return {
                "memories_deleted": max(0, m),
                "candidates_deleted": max(0, c),
                "conflicts_deleted": max(0, f),
            }
        finally:
            conn.close()


class FirestoreMemoryStore:
    """Firestore Admin SDK store for production multi-instance Phase 33 Memory Intelligence."""

    _SETTINGS_COL = "_yuzin_backend_memory_settings"
    _RECORDS_COL = "_yuzin_backend_memory_records"
    _CANDIDATES_COL = "_yuzin_backend_memory_candidates"
    _CONFLICTS_COL = "_yuzin_backend_memory_conflicts"
    _AUDITS_COL = "_yuzin_backend_memory_audits"
    _IDEM_COL = "_yuzin_backend_memory_idempotency"

    def __init__(self, core: Any) -> None:
        self._core = core

    def _db(self) -> Any:
        return self._core._require_client()

    def get_settings(self, owner_uid: str) -> MemorySettings | None:
        snap = self._db().collection(self._SETTINGS_COL).document(_hash_key(owner_uid)).get()
        if not snap.exists:
            return None
        return MemorySettings.from_dict(snap.to_dict() or {})

    def save_settings(self, settings: MemorySettings) -> None:
        self._db().collection(self._SETTINGS_COL).document(_hash_key(settings.owner_uid)).set(settings.to_dict())

    def save_memory(self, record: MemoryRecord) -> None:
        doc_id = _hash_key(f"{record.owner_uid}:{record.memory_id}")
        self._db().collection(self._RECORDS_COL).document(doc_id).set(record.to_dict())

    def get_memory(self, owner_uid: str, memory_id: str) -> MemoryRecord | None:
        doc_id = _hash_key(f"{owner_uid}:{memory_id}")
        snap = self._db().collection(self._RECORDS_COL).document(doc_id).get()
        if not snap.exists:
            return None
        d = snap.to_dict() or {}
        if d.get("owner_uid") != owner_uid:
            return None
        return MemoryRecord.from_dict(d)

    def list_memories(self, owner_uid: str, *, include_inactive: bool = False) -> list[MemoryRecord]:
        snaps = self._db().collection(self._RECORDS_COL).where("owner_uid", "==", owner_uid).stream()
        items = [MemoryRecord.from_dict(s.to_dict() or {}) for s in snaps]
        if not include_inactive:
            items = [r for r in items if r.lifecycle_state == MemoryLifecycleState.ACTIVE]
        return items

    def delete_memory(self, owner_uid: str, memory_id: str) -> bool:
        doc_id = _hash_key(f"{owner_uid}:{memory_id}")
        ref = self._db().collection(self._RECORDS_COL).document(doc_id)
        snap = ref.get()
        if not snap.exists:
            return False
        ref.delete()
        return True

    def save_candidate(self, candidate: MemoryCandidate) -> None:
        doc_id = _hash_key(f"{candidate.owner_uid}:{candidate.candidate_id}")
        self._db().collection(self._CANDIDATES_COL).document(doc_id).set(candidate.to_dict())

    def get_candidate(self, owner_uid: str, candidate_id: str) -> MemoryCandidate | None:
        doc_id = _hash_key(f"{owner_uid}:{candidate_id}")
        snap = self._db().collection(self._CANDIDATES_COL).document(doc_id).get()
        if not snap.exists:
            return None
        d = snap.to_dict() or {}
        if d.get("owner_uid") != owner_uid:
            return None
        return MemoryCandidate.from_dict(d)

    def list_candidates(self, owner_uid: str) -> list[MemoryCandidate]:
        snaps = self._db().collection(self._CANDIDATES_COL).where("owner_uid", "==", owner_uid).stream()
        return [MemoryCandidate.from_dict(s.to_dict() or {}) for s in snaps]

    def delete_candidate(self, owner_uid: str, candidate_id: str) -> bool:
        doc_id = _hash_key(f"{owner_uid}:{candidate_id}")
        ref = self._db().collection(self._CANDIDATES_COL).document(doc_id)
        if not ref.get().exists:
            return False
        ref.delete()
        return True

    def save_conflict(self, conflict: MemoryConflict) -> None:
        doc_id = _hash_key(f"{conflict.owner_uid}:{conflict.conflict_id}")
        self._db().collection(self._CONFLICTS_COL).document(doc_id).set(conflict.to_dict())

    def list_conflicts(self, owner_uid: str) -> list[MemoryConflict]:
        snaps = self._db().collection(self._CONFLICTS_COL).where("owner_uid", "==", owner_uid).stream()
        return [MemoryConflict.from_dict(s.to_dict() or {}) for s in snaps]

    def append_audit(self, event: MemoryAuditEvent) -> None:
        doc_id = _hash_key(f"{event.owner_uid}:{event.event_id}")
        self._db().collection(self._AUDITS_COL).document(doc_id).set(event.to_dict())

    def list_audits(self, owner_uid: str) -> list[MemoryAuditEvent]:
        snaps = self._db().collection(self._AUDITS_COL).where("owner_uid", "==", owner_uid).stream()
        events = [MemoryAuditEvent.from_dict(s.to_dict() or {}) for s in snaps]
        events.sort(key=lambda e: e.created_at_ms, reverse=True)
        return events[:100]

    def get_idempotency(self, owner_uid: str, key: str) -> MemoryRecord | None:
        doc_id = _hash_key(f"{owner_uid}:{key}")
        snap = self._db().collection(self._IDEM_COL).document(doc_id).get()
        if not snap.exists:
            return None
        return MemoryRecord.from_dict(snap.to_dict() or {})

    def save_idempotency(self, owner_uid: str, key: str, record: MemoryRecord) -> None:
        doc_id = _hash_key(f"{owner_uid}:{key}")
        self._db().collection(self._IDEM_COL).document(doc_id).set(record.to_dict())

    def delete_user_memories(self, owner_uid: str) -> dict[str, int]:
        db = self._db()
        deleted = {"memories_deleted": 0, "candidates_deleted": 0, "conflicts_deleted": 0}
        for col, key in (
            (self._RECORDS_COL, "memories_deleted"),
            (self._CANDIDATES_COL, "candidates_deleted"),
            (self._CONFLICTS_COL, "conflicts_deleted"),
        ):
            for s in db.collection(col).where("owner_uid", "==", owner_uid).stream():
                s.reference.delete()
                deleted[key] += 1
        db.collection(self._SETTINGS_COL).document(_hash_key(owner_uid)).delete()
        for col in (self._AUDITS_COL, self._IDEM_COL):
            for s in db.collection(col).where("owner_uid", "==", owner_uid).stream():
                s.reference.delete()
        return deleted
