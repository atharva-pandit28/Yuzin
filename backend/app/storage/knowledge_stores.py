from __future__ import annotations

import hashlib
import json
import sqlite3
import threading
from typing import Any

from app.core.errors import StorageUnavailableError
from app.knowledge.models import (
    DocumentFormat,
    EmbeddingStatus,
    KnowledgeChunk,
    KnowledgeCollection,
    KnowledgeDocument,
    KnowledgeState,
)


def _hash_key(raw: str) -> str:
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def _col_to_dict(c: KnowledgeCollection) -> dict[str, Any]:
    return {
        "collection_id": c.collection_id,
        "owner_uid": c.owner_uid,
        "name": c.name,
        "description": c.description,
        "created_at_ms": c.created_at_ms,
        "updated_at_ms": c.updated_at_ms,
        "is_default": c.is_default,
    }


def _col_from_dict(d: dict[str, Any]) -> KnowledgeCollection:
    return KnowledgeCollection(
        collection_id=str(d["collection_id"]),
        owner_uid=str(d["owner_uid"]),
        name=str(d["name"]),
        description=str(d.get("description") or ""),
        created_at_ms=int(d.get("created_at_ms") or 0),
        updated_at_ms=int(d.get("updated_at_ms") or 0),
        is_default=bool(d.get("is_default", False)),
    )


def _doc_from_dict(d: dict[str, Any]) -> KnowledgeDocument:
    return KnowledgeDocument(
        doc_id=str(d["doc_id"]),
        owner_uid=str(d["owner_uid"]),
        collection_id=str(d["collection_id"]),
        title=str(d["title"]),
        source_name=str(d.get("source_name") or ""),
        doc_format=DocumentFormat(str(d["format"])),
        mime_type=str(d.get("mime_type") or ""),
        content_sha256=str(d.get("content_sha256") or ""),
        byte_size=int(d.get("byte_size") or 0),
        version=int(d.get("version") or 1),
        status=KnowledgeState(str(d.get("status") or KnowledgeState.INDEXED.value)),
        chunk_count=int(d.get("chunk_count") or 0),
        word_count=int(d.get("word_count") or 0),
        page_count=int(d.get("page_count") or 1),
        language=str(d.get("language") or "en"),
        author=str(d.get("author") or ""),
        published_at=str(d.get("published_at") or ""),
        embedding_model=d.get("embedding_model"),
        embedding_status=EmbeddingStatus(str(d.get("embedding_status") or EmbeddingStatus.NOT_CONFIGURED.value)),
        error_code=d.get("error_code"),
        error_message=d.get("error_message"),
        created_at_ms=int(d.get("created_at_ms") or 0),
        updated_at_ms=int(d.get("updated_at_ms") or 0),
        superseded_by_version=d.get("superseded_by_version"),
        is_active=bool(d.get("is_active", True)),
    )


def _chunk_from_dict(d: dict[str, Any]) -> KnowledgeChunk:
    raw_emb = d.get("embedding")
    emb = tuple(float(v) for v in raw_emb) if isinstance(raw_emb, list) else None
    return KnowledgeChunk(
        chunk_id=str(d["chunk_id"]),
        doc_id=str(d["doc_id"]),
        owner_uid=str(d["owner_uid"]),
        collection_id=str(d["collection_id"]),
        doc_title=str(d.get("doc_title") or ""),
        source_name=str(d.get("source_name") or ""),
        version=int(d.get("version") or 1),
        ordinal=int(d.get("ordinal") or 0),
        section_title=str(d.get("section_title") or ""),
        section_path=str(d.get("section_path") or ""),
        page_number=d.get("page_number"),
        content=str(d.get("content") or ""),
        content_sha256=str(d.get("content_sha256") or ""),
        char_count=int(d.get("char_count") or 0),
        word_count=int(d.get("word_count") or 0),
        keywords=tuple(str(k) for k in d.get("keywords") or ()),
        is_active=bool(d.get("is_active", True)),
        embedding=emb,
        embedding_model=d.get("embedding_model"),
        embedding_dim=d.get("embedding_dim"),
        has_injection_signal=bool(d.get("has_injection_signal", False)),
        created_at_ms=int(d.get("created_at_ms") or 0),
    )


class InMemoryKnowledgeStore:
    """Development/test-only in-memory Knowledge Store."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._collections: dict[tuple[str, str], KnowledgeCollection] = {}
        self._documents: dict[tuple[str, str], KnowledgeDocument] = {}
        self._chunks: dict[str, KnowledgeChunk] = {}

    def list_collections(self, owner_uid: str) -> list[KnowledgeCollection]:
        with self._lock:
            items = [c for (uid, _cid), c in self._collections.items() if uid == owner_uid]
        items.sort(key=lambda c: (not c.is_default, c.created_at_ms))
        return items

    def save_collection(self, collection: KnowledgeCollection) -> None:
        with self._lock:
            self._collections[(collection.owner_uid, collection.collection_id)] = collection

    def get_collection(self, owner_uid: str, collection_id: str) -> KnowledgeCollection | None:
        with self._lock:
            return self._collections.get((owner_uid, collection_id))

    def delete_collection(self, owner_uid: str, collection_id: str) -> bool:
        with self._lock:
            return self._collections.pop((owner_uid, collection_id), None) is not None

    def list_documents(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        include_inactive: bool = False,
    ) -> list[KnowledgeDocument]:
        with self._lock:
            docs = [
                d
                for (uid, _did), d in self._documents.items()
                if uid == owner_uid
                and (not collection_id or d.collection_id == collection_id)
                and (include_inactive or d.is_active)
            ]
        docs.sort(key=lambda d: d.updated_at_ms, reverse=True)
        return docs

    def get_document(self, owner_uid: str, doc_id: str) -> KnowledgeDocument | None:
        with self._lock:
            return self._documents.get((owner_uid, doc_id))

    def find_document_any_owner(self, doc_id: str) -> KnowledgeDocument | None:
        with self._lock:
            for (_uid, did), d in self._documents.items():
                if did == doc_id:
                    return d
        return None

    def save_document_and_chunks(
        self,
        document: KnowledgeDocument,
        chunks: list[KnowledgeChunk],
        *,
        deactivate_previous_versions_of_doc: str | None = None,
    ) -> int:
        superseded = 0
        with self._lock:
            if deactivate_previous_versions_of_doc:
                old_ids = [
                    cid
                    for cid, ch in self._chunks.items()
                    if ch.owner_uid == document.owner_uid
                    and ch.doc_id == deactivate_previous_versions_of_doc
                    and ch.is_active
                ]
                for cid in old_ids:
                    del self._chunks[cid]
                    superseded += 1
            self._documents[(document.owner_uid, document.doc_id)] = document
            for ch in chunks:
                self._chunks[ch.chunk_id] = ch
        return superseded

    def move_documents_to_collection(
        self,
        owner_uid: str,
        *,
        from_collection_id: str,
        to_collection_id: str,
    ) -> int:
        moved = 0
        with self._lock:
            for key, d in list(self._documents.items()):
                if key[0] == owner_uid and d.collection_id == from_collection_id:
                    self._documents[key] = KnowledgeDocument(**{**d.__dict__, "collection_id": to_collection_id})
                    moved += 1
            for cid, ch in list(self._chunks.items()):
                if ch.owner_uid == owner_uid and ch.collection_id == from_collection_id:
                    self._chunks[cid] = KnowledgeChunk(**{**ch.__dict__, "collection_id": to_collection_id})
        return moved

    def list_chunks(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        doc_id: str | None = None,
        active_only: bool = True,
    ) -> list[KnowledgeChunk]:
        with self._lock:
            return [
                ch
                for ch in self._chunks.values()
                if ch.owner_uid == owner_uid
                and (not collection_id or ch.collection_id == collection_id)
                and (not doc_id or ch.doc_id == doc_id)
                and (not active_only or ch.is_active)
            ]

    def delete_document_cascade(self, owner_uid: str, doc_id: str) -> tuple[bool, int]:
        with self._lock:
            existed = self._documents.pop((owner_uid, doc_id), None) is not None
            removed = 0
            for cid in [k for k, ch in self._chunks.items() if ch.owner_uid == owner_uid and ch.doc_id == doc_id]:
                del self._chunks[cid]
                removed += 1
            return existed, removed

    def delete_user_knowledge(self, owner_uid: str) -> dict[str, int]:
        with self._lock:
            col_keys = [k for k in self._collections if k[0] == owner_uid]
            doc_keys = [k for k in self._documents if k[0] == owner_uid]
            chunk_keys = [k for k, ch in self._chunks.items() if ch.owner_uid == owner_uid]
            for k in col_keys:
                del self._collections[k]
            for k in doc_keys:
                del self._documents[k]
            for k in chunk_keys:
                del self._chunks[k]
            return {
                "knowledge_collections_deleted": len(col_keys),
                "knowledge_documents_deleted": len(doc_keys),
                "knowledge_chunks_deleted": len(chunk_keys),
            }


class SqliteKnowledgeStore:
    """WAL SQLite persistent Knowledge Store sharing `SqliteSharedSecurityStorage` DB."""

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
                    CREATE TABLE IF NOT EXISTS knowledge_collections (
                        owner_uid TEXT NOT NULL,
                        collection_id TEXT NOT NULL,
                        payload_json TEXT NOT NULL,
                        PRIMARY KEY (owner_uid, collection_id)
                    );
                    CREATE TABLE IF NOT EXISTS knowledge_documents (
                        doc_id TEXT PRIMARY KEY,
                        owner_uid TEXT NOT NULL,
                        collection_id TEXT NOT NULL,
                        updated_at_ms INTEGER NOT NULL,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        payload_json TEXT NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS idx_know_docs_owner ON knowledge_documents(owner_uid, updated_at_ms DESC);
                    CREATE TABLE IF NOT EXISTS knowledge_chunks (
                        chunk_id TEXT PRIMARY KEY,
                        doc_id TEXT NOT NULL,
                        owner_uid TEXT NOT NULL,
                        collection_id TEXT NOT NULL,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        payload_json TEXT NOT NULL
                    );
                    CREATE INDEX IF NOT EXISTS idx_know_chunks_owner_col ON knowledge_chunks(owner_uid, collection_id, is_active);
                    CREATE INDEX IF NOT EXISTS idx_know_chunks_doc ON knowledge_chunks(owner_uid, doc_id);
                    """
                )
                conn.commit()
                self._tables_ready = True
            finally:
                conn.close()
        except StorageUnavailableError:
            raise
        except Exception as exc:
            raise StorageUnavailableError("Unable to initialize SQLite knowledge tables.", retryable=True) from exc

    def list_collections(self, owner_uid: str) -> list[KnowledgeCollection]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            rows = conn.execute(
                "SELECT payload_json FROM knowledge_collections WHERE owner_uid = ?;",
                (owner_uid,),
            ).fetchall()
            cols = [_col_from_dict(json.loads(r[0])) for r in rows]
            cols.sort(key=lambda c: (not c.is_default, c.created_at_ms))
            return cols
        finally:
            if conn is not None:
                conn.close()

    def save_collection(self, collection: KnowledgeCollection) -> None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            conn.execute(
                """
                INSERT INTO knowledge_collections(owner_uid, collection_id, payload_json)
                VALUES (?, ?, ?)
                ON CONFLICT(owner_uid, collection_id) DO UPDATE SET payload_json = excluded.payload_json;
                """,
                (collection.owner_uid, collection.collection_id, json.dumps(_col_to_dict(collection))),
            )
            conn.execute("COMMIT;")
        finally:
            if conn is not None:
                conn.close()

    def get_collection(self, owner_uid: str, collection_id: str) -> KnowledgeCollection | None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            row = conn.execute(
                "SELECT payload_json FROM knowledge_collections WHERE owner_uid = ? AND collection_id = ?;",
                (owner_uid, collection_id),
            ).fetchone()
            return _col_from_dict(json.loads(row[0])) if row else None
        finally:
            if conn is not None:
                conn.close()

    def delete_collection(self, owner_uid: str, collection_id: str) -> bool:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            cur = conn.execute(
                "DELETE FROM knowledge_collections WHERE owner_uid = ? AND collection_id = ?;",
                (owner_uid, collection_id),
            )
            conn.execute("COMMIT;")
            return cur.rowcount > 0
        finally:
            if conn is not None:
                conn.close()

    def list_documents(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        include_inactive: bool = False,
    ) -> list[KnowledgeDocument]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            rows = conn.execute(
                "SELECT payload_json FROM knowledge_documents WHERE owner_uid = ? ORDER BY updated_at_ms DESC;",
                (owner_uid,),
            ).fetchall()
            docs = [_doc_from_dict(json.loads(r[0])) for r in rows]
            return [
                d
                for d in docs
                if (not collection_id or d.collection_id == collection_id) and (include_inactive or d.is_active)
            ]
        finally:
            if conn is not None:
                conn.close()

    def get_document(self, owner_uid: str, doc_id: str) -> KnowledgeDocument | None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            row = conn.execute(
                "SELECT payload_json FROM knowledge_documents WHERE doc_id = ? AND owner_uid = ?;",
                (doc_id, owner_uid),
            ).fetchone()
            return _doc_from_dict(json.loads(row[0])) if row else None
        finally:
            if conn is not None:
                conn.close()

    def find_document_any_owner(self, doc_id: str) -> KnowledgeDocument | None:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            row = conn.execute("SELECT payload_json FROM knowledge_documents WHERE doc_id = ?;", (doc_id,)).fetchone()
            return _doc_from_dict(json.loads(row[0])) if row else None
        finally:
            if conn is not None:
                conn.close()

    def save_document_and_chunks(
        self,
        document: KnowledgeDocument,
        chunks: list[KnowledgeChunk],
        *,
        deactivate_previous_versions_of_doc: str | None = None,
    ) -> int:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        superseded = 0
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            if deactivate_previous_versions_of_doc:
                cur = conn.execute(
                    "DELETE FROM knowledge_chunks WHERE owner_uid = ? AND doc_id = ?;",
                    (document.owner_uid, deactivate_previous_versions_of_doc),
                )
                superseded = max(0, cur.rowcount)
            conn.execute(
                """
                INSERT INTO knowledge_documents(doc_id, owner_uid, collection_id, updated_at_ms, is_active, payload_json)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(doc_id) DO UPDATE SET
                    collection_id = excluded.collection_id,
                    updated_at_ms = excluded.updated_at_ms,
                    is_active = excluded.is_active,
                    payload_json = excluded.payload_json;
                """,
                (
                    document.doc_id,
                    document.owner_uid,
                    document.collection_id,
                    document.updated_at_ms,
                    1 if document.is_active else 0,
                    json.dumps(document.to_dict()),
                ),
            )
            for ch in chunks:
                conn.execute(
                    """
                    INSERT INTO knowledge_chunks(chunk_id, doc_id, owner_uid, collection_id, is_active, payload_json)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(chunk_id) DO UPDATE SET payload_json = excluded.payload_json;
                    """,
                    (
                        ch.chunk_id,
                        ch.doc_id,
                        ch.owner_uid,
                        ch.collection_id,
                        1 if ch.is_active else 0,
                        json.dumps(ch.to_dict(include_embedding=True)),
                    ),
                )
            conn.execute("COMMIT;")
            return superseded
        finally:
            if conn is not None:
                conn.close()

    def move_documents_to_collection(
        self,
        owner_uid: str,
        *,
        from_collection_id: str,
        to_collection_id: str,
    ) -> int:
        self._ensure_tables()
        docs = self.list_documents(owner_uid, collection_id=from_collection_id, include_inactive=True)
        chunks = self.list_chunks(owner_uid, collection_id=from_collection_id, active_only=False)
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            for d in docs:
                nd = KnowledgeDocument(**{**d.__dict__, "collection_id": to_collection_id})
                conn.execute(
                    "UPDATE knowledge_documents SET collection_id = ?, payload_json = ? WHERE doc_id = ? AND owner_uid = ?;",
                    (to_collection_id, json.dumps(nd.to_dict()), nd.doc_id, owner_uid),
                )
            for ch in chunks:
                nch = KnowledgeChunk(**{**ch.__dict__, "collection_id": to_collection_id})
                conn.execute(
                    "UPDATE knowledge_chunks SET collection_id = ?, payload_json = ? WHERE chunk_id = ? AND owner_uid = ?;",
                    (to_collection_id, json.dumps(nch.to_dict(include_embedding=True)), nch.chunk_id, owner_uid),
                )
            conn.execute("COMMIT;")
            return len(docs)
        finally:
            if conn is not None:
                conn.close()

    def list_chunks(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        doc_id: str | None = None,
        active_only: bool = True,
    ) -> list[KnowledgeChunk]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            rows = conn.execute(
                "SELECT payload_json FROM knowledge_chunks WHERE owner_uid = ?;",
                (owner_uid,),
            ).fetchall()
            out = [_chunk_from_dict(json.loads(r[0])) for r in rows]
            return [
                ch
                for ch in out
                if (not collection_id or ch.collection_id == collection_id)
                and (not doc_id or ch.doc_id == doc_id)
                and (not active_only or ch.is_active)
            ]
        finally:
            if conn is not None:
                conn.close()

    def delete_document_cascade(self, owner_uid: str, doc_id: str) -> tuple[bool, int]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            d_cur = conn.execute("DELETE FROM knowledge_documents WHERE owner_uid = ? AND doc_id = ?;", (owner_uid, doc_id))
            c_cur = conn.execute("DELETE FROM knowledge_chunks WHERE owner_uid = ? AND doc_id = ?;", (owner_uid, doc_id))
            conn.execute("COMMIT;")
            return d_cur.rowcount > 0, max(0, c_cur.rowcount)
        finally:
            if conn is not None:
                conn.close()

    def delete_user_knowledge(self, owner_uid: str) -> dict[str, int]:
        self._ensure_tables()
        conn: sqlite3.Connection | None = None
        try:
            conn = self._core._connect()  # noqa: SLF001
            conn.execute("BEGIN IMMEDIATE;")
            c1 = max(0, conn.execute("DELETE FROM knowledge_collections WHERE owner_uid = ?;", (owner_uid,)).rowcount)
            c2 = max(0, conn.execute("DELETE FROM knowledge_documents WHERE owner_uid = ?;", (owner_uid,)).rowcount)
            c3 = max(0, conn.execute("DELETE FROM knowledge_chunks WHERE owner_uid = ?;", (owner_uid,)).rowcount)
            conn.execute("COMMIT;")
            return {
                "knowledge_collections_deleted": c1,
                "knowledge_documents_deleted": c2,
                "knowledge_chunks_deleted": c3,
            }
        finally:
            if conn is not None:
                conn.close()


class FirestoreKnowledgeStore:
    """Firestore Admin-SDK persistent Knowledge Store scoped by hashed owner UID."""

    def __init__(self, core: Any) -> None:
        self._core = core

    def list_collections(self, owner_uid: str) -> list[KnowledgeCollection]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        cols: list[KnowledgeCollection] = []
        for snap in db.collection("_yuzin_backend_knowledge_collections").where("owner_uid_hash", "==", uid_hash).stream():
            data = snap.to_dict() or {}
            cols.append(_col_from_dict(data))
        cols.sort(key=lambda c: (not c.is_default, c.created_at_ms))
        return cols

    def save_collection(self, collection: KnowledgeCollection) -> None:
        db = self._core._require_client()  # noqa: SLF001
        doc_key = _hash_key(f"{collection.owner_uid}:{collection.collection_id}")
        payload = _col_to_dict(collection)
        payload["owner_uid_hash"] = _hash_key(collection.owner_uid)
        db.collection("_yuzin_backend_knowledge_collections").document(doc_key).set(payload)

    def get_collection(self, owner_uid: str, collection_id: str) -> KnowledgeCollection | None:
        db = self._core._require_client()  # noqa: SLF001
        snap = db.collection("_yuzin_backend_knowledge_collections").document(_hash_key(f"{owner_uid}:{collection_id}")).get()
        return _col_from_dict(snap.to_dict() or {}) if snap.exists else None

    def delete_collection(self, owner_uid: str, collection_id: str) -> bool:
        db = self._core._require_client()  # noqa: SLF001
        ref = db.collection("_yuzin_backend_knowledge_collections").document(_hash_key(f"{owner_uid}:{collection_id}"))
        existed = ref.get().exists
        ref.delete()
        return existed

    def list_documents(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        include_inactive: bool = False,
    ) -> list[KnowledgeDocument]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        docs = [
            _doc_from_dict(snap.to_dict() or {})
            for snap in db.collection("_yuzin_backend_knowledge_documents").where("owner_uid_hash", "==", uid_hash).stream()
        ]
        docs = [d for d in docs if (not collection_id or d.collection_id == collection_id) and (include_inactive or d.is_active)]
        docs.sort(key=lambda d: d.updated_at_ms, reverse=True)
        return docs

    def get_document(self, owner_uid: str, doc_id: str) -> KnowledgeDocument | None:
        doc = self.find_document_any_owner(doc_id)
        return doc if doc is not None and doc.owner_uid == owner_uid else None

    def find_document_any_owner(self, doc_id: str) -> KnowledgeDocument | None:
        db = self._core._require_client()  # noqa: SLF001
        snap = db.collection("_yuzin_backend_knowledge_documents").document(_hash_key(doc_id)).get()
        return _doc_from_dict(snap.to_dict() or {}) if snap.exists else None

    def save_document_and_chunks(
        self,
        document: KnowledgeDocument,
        chunks: list[KnowledgeChunk],
        *,
        deactivate_previous_versions_of_doc: str | None = None,
    ) -> int:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(document.owner_uid)
        superseded = 0
        if deactivate_previous_versions_of_doc:
            for snap in db.collection("_yuzin_backend_knowledge_chunks").where("doc_id", "==", deactivate_previous_versions_of_doc).stream():
                data = snap.to_dict() or {}
                if data.get("owner_uid_hash") == uid_hash:
                    snap.reference.delete()
                    superseded += 1
        d_payload = document.to_dict()
        d_payload["owner_uid_hash"] = uid_hash
        db.collection("_yuzin_backend_knowledge_documents").document(_hash_key(document.doc_id)).set(d_payload)
        for ch in chunks:
            c_payload = ch.to_dict(include_embedding=True)
            c_payload["owner_uid_hash"] = uid_hash
            db.collection("_yuzin_backend_knowledge_chunks").document(_hash_key(ch.chunk_id)).set(c_payload)
        return superseded

    def move_documents_to_collection(
        self,
        owner_uid: str,
        *,
        from_collection_id: str,
        to_collection_id: str,
    ) -> int:
        docs = self.list_documents(owner_uid, collection_id=from_collection_id, include_inactive=True)
        chunks = self.list_chunks(owner_uid, collection_id=from_collection_id, active_only=False)
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        for d in docs:
            nd = KnowledgeDocument(**{**d.__dict__, "collection_id": to_collection_id})
            p = nd.to_dict()
            p["owner_uid_hash"] = uid_hash
            db.collection("_yuzin_backend_knowledge_documents").document(_hash_key(nd.doc_id)).set(p)
        for ch in chunks:
            nch = KnowledgeChunk(**{**ch.__dict__, "collection_id": to_collection_id})
            p = nch.to_dict(include_embedding=True)
            p["owner_uid_hash"] = uid_hash
            db.collection("_yuzin_backend_knowledge_chunks").document(_hash_key(nch.chunk_id)).set(p)
        return len(docs)

    def list_chunks(
        self,
        owner_uid: str,
        *,
        collection_id: str | None = None,
        doc_id: str | None = None,
        active_only: bool = True,
    ) -> list[KnowledgeChunk]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        chunks = [
            _chunk_from_dict(snap.to_dict() or {})
            for snap in db.collection("_yuzin_backend_knowledge_chunks").where("owner_uid_hash", "==", uid_hash).stream()
        ]
        return [
            ch
            for ch in chunks
            if (not collection_id or ch.collection_id == collection_id)
            and (not doc_id or ch.doc_id == doc_id)
            and (not active_only or ch.is_active)
        ]

    def delete_document_cascade(self, owner_uid: str, doc_id: str) -> tuple[bool, int]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        doc = self.get_document(owner_uid, doc_id)
        if doc is None:
            return False, 0
        db.collection("_yuzin_backend_knowledge_documents").document(_hash_key(doc_id)).delete()
        removed = 0
        for snap in db.collection("_yuzin_backend_knowledge_chunks").where("doc_id", "==", doc_id).stream():
            if (snap.to_dict() or {}).get("owner_uid_hash") == uid_hash:
                snap.reference.delete()
                removed += 1
        return True, removed

    def delete_user_knowledge(self, owner_uid: str) -> dict[str, int]:
        db = self._core._require_client()  # noqa: SLF001
        uid_hash = _hash_key(owner_uid)
        counts = {"knowledge_collections_deleted": 0, "knowledge_documents_deleted": 0, "knowledge_chunks_deleted": 0}
        for col_name, key in (
            ("_yuzin_backend_knowledge_collections", "knowledge_collections_deleted"),
            ("_yuzin_backend_knowledge_documents", "knowledge_documents_deleted"),
            ("_yuzin_backend_knowledge_chunks", "knowledge_chunks_deleted"),
        ):
            for snap in db.collection(col_name).where("owner_uid_hash", "==", uid_hash).stream():
                snap.reference.delete()
                counts[key] += 1
        return counts
