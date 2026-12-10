# YUZIN PHASE 32 — CHUNKING, DEDUPLICATION & INDEXING REPORT

**Date:** 2026-12-10  
**Components Audited & Extended:**  
- Backend: `backend/app/knowledge/chunker.py`, `backend/app/knowledge/engine.py`, `backend/app/storage/knowledge_stores.py`  
- Android: `app/src/main/java/com/example/domain/knowledge/studio/KnowledgeProcessingPipeline.kt`, `app/src/main/java/com/example/domain/knowledge/studio/KnowledgeStudioManager.kt`, `app/src/main/java/com/example/data/local/KnowledgeStudioDao.kt`

---

## 1. Content Normalization & Chunking Strategy

### 1.1 `DocumentNormalizer` & `DocumentChunker` (Backend)
- **Normalization (`chunker.py`):** Normalizes CRLF/CR to LF, strips ASCII control characters (`0x00–0x08`, `0x0B–0x0C`, `0x0E–0x1F`, `0x7F`), collapses trailing spaces and excess blank lines (`\n{3,}` -> `\n\n`) while keeping paragraph boundaries, list prefixes, and Markdown/table pipes intact.
- **Section & Hierarchy Tracking:** Maintains an active `heading_stack` across heading levels (`1..6`) so each chunk carries both `section_title` and full breadcrumb `section_path` (`"Parent > Subheading"`) plus optional `page_number`.
- **Sliding Window & Block Preservation:** Default `max_chunk_chars = 750` and `overlap_chars = 120` (clamped safely to `<= max_chunk_chars // 2`). Splits along paragraph (`\n\n`) boundaries first; oversized blocks fall back to sentence/character windows with overlap so context is not clipped mid-sentence.
- **Determinism & Deduplication:** Within each ingestion run, identical normalized chunk windows are deduplicated by `sha256_text` before chunk emission; each emitted `KnowledgeChunk` records `chunk_id`, `doc_id`, `owner_uid`, `collection_id`, `version`, `ordinal`, `content_sha256`, top 8 non-stopword `keywords`, `has_injection_signal`, and `is_active = True`.
- **Quota Guardrail:** Chunks per document capped at `KnowledgeQuotaConfig.max_chunks_per_document = 400`.

### 1.2 Android `KnowledgeProcessingPipeline` & Room v16 Indexing
- Performs semantic/paragraph chunking with word/character limits, SHA-256 content deduplication (`contentHashSha256`), language detection, reliability scoring, and quality issue reporting (`QualitySeverity.INFO` / `WARNING` / `BLOCKING`).
- Persists documents and chunks into existing Room v16 tables (`knowledge_documents`, `knowledge_chunks`, `knowledge_ingestion_jobs`) without altering schema version `16`.
- Publishes approved active chunks directly into `SemanticKnowledgeRetriever` so newly ingested or re-indexed documents become immediately searchable in-app.

---

## 2. Truthful Knowledge Index States

Phase 32 replaces vague status text with deterministic, truthful states derived from actual indexed records and embedding availability:

- **Backend `KnowledgeState` (`models.py`):** `EMPTY`, `IMPORTING`, `PROCESSING`, `INDEXING`, `INDEXED`, `PARTIALLY_INDEXED`, `FAILED`.
- **Backend `SearchMode` (`models.py`):** `KEYWORD_ONLY` (when embedding status is not `AVAILABLE`), `SEMANTIC_READY`, `HYBRID_READY`.
- **Android `KnowledgeStudioManager`:** Derives collection counts, active/inactive documents, total chunk counts, and reports truthful retrieval capability (`KEYWORD_ONLY` / `NOT_CONFIGURED`) because `UnconfiguredEmbeddingProvider` has no live cloud or local dense embedding backend configured.

---

## 3. Re-Indexing & Index Consistency Audit

- **Atomic Version Superseding (`save_document_and_chunks`):** Re-ingesting or calling `/v1/knowledge/documents/{doc_id}/reindex` increments `version` (`v1 -> v2`), marks prior versions `is_active = False` (`superseded_by_version = new_version`), and deactivates all older version chunks so stale revisions can never appear in active retrieval results.
- **Consistency Audit (`audit_index_consistency` on Backend; `auditIndexConsistency` on Android):** Inspects active documents vs. active chunks, detects any `orphan_chunks` (chunks referencing missing or inactive documents) and `zero_chunk_active_docs`, and reports `healthy: true/false` directly to `/v1/knowledge/audit` and the Knowledge Studio audit UI.

---

## 4. Verification Results

- **Backend:** Verified in `test_knowledge_ingestion.py` (heading-aware chunking, SHA-256 hashes, zero empty chunks) and `test_knowledge_security_lifecycle.py` (reprocessing supersedes v1, deactivates stale chunks, index consistency audit returns zero orphans).
- **Android:** Verified in `YuzinPhase32KnowledgeEngineTest.kt` (re-indexing removes stale chunks from retriever, index consistency audit passes cleanly with 0 orphans) and all 16 existing `YuzinPhase26KnowledgeIntelligenceTest` / 17 `YuzinPhase25KnowledgeStudioTest` checks.
