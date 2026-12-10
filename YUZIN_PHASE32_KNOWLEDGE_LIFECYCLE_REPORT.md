# YUZIN PHASE 32 — KNOWLEDGE LIFECYCLE, COLLECTIONS & CONSISTENCY REPORT

**Date:** 2026-12-10  
**Scope:** Collections Organization, Versioning & Re-Indexing, Stale Chunk Suppression, Safe Document Deletion, Restart Persistence, and Index Consistency Auditing.

---

## 1. Personal Knowledge Collections CRUD

Both Android (`KnowledgeStudioManager`) and Backend (`KnowledgeEngine` + `KnowledgeStoreProtocol`) support organizing knowledge into named collections (`"default"` / `"General Library"` auto-provisioned):

- **Create Collection:** Enforces non-empty trimmed name, rejects duplicate names per owner (`COLLECTION_NAME_DUPLICATE` / validation), enforces per-user quota (`KnowledgeQuotaConfig.max_collections_per_user = 32` on backend).
- **Rename / Update Description:** `PATCH /v1/knowledge/collections/{col_id}` and Android `renameCollection(...)` update metadata atomically while preserving existing document memberships.
- **Delete Collection:**
  - Safe non-destructive default (`delete_documents=False`): moves contained documents back to the `"default"` (`General Library`) collection rather than silently destroying user files (`DEFAULT_COLLECTION_PROTECTED` prevents deleting `"default"`).
  - Explicit cascade mode (`delete_documents=True`): removes all owned documents and associated chunks in that collection cleanly.
- **Scoped Retrieval:** Both Android `SemanticKnowledgeRetriever` and Backend `HybridRetrievalEngine` accept `collection_id` so users can isolate search/grounded Q&A to a specific collection without cross-collection noise.

---

## 2. Document Versioning, Updates & Re-Indexing

1. **Initial Ingest (`version = 1`):** Computes raw SHA-256 (`content_sha256`), extracts text & sections, emits versioned chunks (`{doc_id}_v1_c{ordinal}`), and marks document `status = INDEXED`, `is_active = True`.
2. **Document Update / Re-Ingest (`doc_id_to_update`):**
   - Increments `version` monotonically (`v1 -> v2 -> v3 ...`).
   - Marks prior document version `is_active = False` and sets `superseded_by_version = new_version`.
   - Deactivates all prior-version chunks (`is_active = False` in `SqliteKnowledgeStore` / `FirestoreKnowledgeStore` / `InMemoryKnowledgeStore`, and removes old chunks from Android `SemanticKnowledgeRetriever` & Room active queries).
3. **Re-Index (`POST /v1/knowledge/documents/{doc_id}/reindex` / Android `reprocessDocument`):** Re-chunks and refreshes index metadata deterministically across active storage without leaving duplicate or stale chunks behind.

---

## 3. Safe Document Deletion & Restart Persistence

- **Document Delete (`DELETE /v1/knowledge/documents/{doc_id}` / Android `deleteDocument`):** Removes document record + every associated chunk across `knowledge_documents`, `knowledge_chunks`, and in-memory search indices; deleted documents never match subsequent retrieval queries.
- **Restart & Storage Continuity:**
  - Backend `SqliteKnowledgeStore` persists collections, documents, chunks, and active flags cleanly to WAL-enabled SQLite (`test_knowledge_security_lifecycle.py` verifies creation -> restart -> re-load -> delete continuity).
  - Android persists documents, chunks, and jobs inside Room v16 (`AppDatabase`), restoring indexed chunks for the signed-in owner on launch.

---

## 4. Index Consistency Auditing

Both layers expose deterministic index health auditing:

- **Backend `GET /v1/knowledge/audit` (`audit_index_consistency`):** Scans active documents and chunks for an `owner_uid`, checking for:
  - `orphan_chunks` (chunks referencing nonexistent or inactive/deleted documents),
  - `zero_chunk_active_docs` (documents marked active without indexed chunks),
  - mismatches between stored `doc.chunk_count` and live active chunks.
- **Android `KnowledgeStudioManager.auditIndexConsistency`:** Cross-checks Room `knowledge_documents`, `knowledge_chunks`, and `SemanticKnowledgeRetriever` in-memory count, flagging or purging stale orphan chunks automatically.

---

## 5. Verification Evidence

- **Backend (`test_knowledge_security_lifecycle.py`):** Verified SQLite persistence across engine re-instantiation, v1 -> v2 superseding suppressing stale v1 tokens (`DEPRECATED_V1_TOKEN_CAP_1000`), collection delete moving/cascading cleanly, zero orphan chunks reported by audit, and account wipe deleting 100% of collections/documents/chunks.
- **Android (`YuzinPhase32KnowledgeEngineTest.kt`):** Verified collection create/rename/scoped-search/safe-delete, document v2 re-indexing replacing old chunk content immediately, and index consistency audit reporting 0 orphans.
