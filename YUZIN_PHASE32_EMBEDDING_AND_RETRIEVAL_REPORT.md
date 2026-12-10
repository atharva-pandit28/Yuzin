# YUZIN PHASE 32 — EMBEDDING & HYBRID RETRIEVAL REPORT

**Date:** 2026-12-10  
**Components Audited & Extended:**  
- Backend: `backend/app/knowledge/embeddings.py`, `backend/app/knowledge/retrieval.py`  
- Android: `app/src/main/java/com/example/domain/knowledge/SemanticKnowledgeRetriever.kt`, `app/src/main/java/com/example/domain/knowledge/rag/HybridRagEngine.kt`, `app/src/main/java/com/example/domain/knowledge/rag/RagModelsAndEmbeddings.kt`

---

## 1. Truthful Embedding Provider Architecture

Phase 32 strictly prohibits fabricating dummy embeddings or claiming active cloud vector search when no embedding backend is configured:

| Environment | Provider Implementation | Current Runtime Status | Search Mode Reported | Notes |
|---|---|---|---|---|
| **Backend Default** | `UnconfiguredEmbeddingProvider` | `EmbeddingStatus.NOT_CONFIGURED` | `SearchMode.KEYWORD_ONLY` | Reason explicitly states Groq supplies text generation only and does not provide an embedding API. |
| **Backend Callable Adapter** | `CallableEmbeddingProvider` | `AVAILABLE` / `TEMPORARILY_UNAVAILABLE` / `FAILED` | `HYBRID_READY` (when dense vectors + keywords exist) | Validates vector dimension, rejects `NaN`/`Inf` & zero-norm vectors, normalizes L2 vectors, handles bounded batching & transient retries (`max_retries=2`), and degrades gracefully to `KEYWORD_ONLY` on failure. |
| **Android Local Engine** | `UnconfiguredEmbeddingProvider` | `EMBEDDING_PROVIDER_NOT_CONFIGURED` | `KEYWORD_ONLY` | Preserved honest status; UI displays transparent `Keyword Search (Embeddings Not Configured)` telemetry. |

---

## 2. Retrieval Scoring, Filtering & Fusion

### 2.1 Backend `HybridRetrievalEngine` (`retrieval.py`)
1. **Owner & Active Enforcement:** Only chunks owned by `owner_uid` with `is_active == True` enter the candidate pool. Optional `collection_id` scopes search cleanly to a single collection.
2. **BM25 + Synonym + Metadata Lexical Scoring (`KeywordSearchEngine`):**
   - Tokenization strips punctuation and applies deterministic suffix stemming (`tokenize_terms`, `_stem_token`).
   - Built-in domain synonym expansion (`auth <-> authentication <-> token <-> jwt`, `quota <-> limit <-> threshold`, `tls <-> encryption <-> cipher`, `backup <-> snapshot <-> recovery`, `version <-> revision <-> reindex`, etc.).
   - Combines BM25 (`k1=1.4`, `b=0.72`) across `doc_title + section_title + keywords + content` with title/heading match bonuses and exact phrase boost.
3. **Dense Cosine Similarity (Optional):** Activated **only** when chunks have real non-empty embedding vectors AND query embedding succeeds from a configured provider (`status == AVAILABLE`). Otherwise vector score stays `0.0` and mode reports `KEYWORD_ONLY`.
4. **Reciprocal Rank Fusion (RRF) & Overlap Diversification:** Combines lexical and dense ranks (`1 / (k + rank)`), penalizes near-duplicate passages from the same document/section so top-k results surface diverse evidence across documents, and attaches adjacent sibling snippets (`previous_excerpt`, `next_excerpt`) from the same document.

### 2.2 Android `SemanticKnowledgeRetriever` & `HybridRagEngine`
- Added **collection filtering** (`collectionFilter: String?`) across indexed chunks (`datasetId` / `collectionId`) in `SemanticKnowledgeRetriever`.
- Preserves existing Phase 20–26 BM25, synonym, trigram, RRF, parent-child context expansion, LRU query cache, and contradiction checking without regressions.

---

## 3. Grounding, Citations & Insufficient Evidence Handling

- **Grounding Threshold:** Queries returning no candidate above minimum evidence threshold set `grounded = False`, `citations = []`, and return an honest insufficient-evidence status rather than inventing citations (`_MIN_EVIDENCE_SCORE`).
- **Structured Citations (`KnowledgeCitation`):** Every grounded result emits `doc_id`, `doc_title`, `source_name`, `collection_id`, `chunk_id`, `section_title`, `section_path`, `page_number`, `version`, `relevance_score`, and `excerpt` for traceable UI inspection.

---

## 4. Verification Evidence

- **Backend (`backend/tests/test_knowledge_retrieval.py`):** **5/5 tests pass**, verifying:
  - Honest `NOT_CONFIGURED` / `KEYWORD_ONLY` behavior under `UnconfiguredEmbeddingProvider`.
  - Hybrid fusion (`HYBRID_READY`) when a `CallableEmbeddingProvider` is supplied, and automatic graceful fallback to `KEYWORD_ONLY` upon transient `TimeoutError`/`ConnectionError`.
  - Collection-scoped filtering (`collection_id`) isolating results across collections.
  - Multi-document synthesis & insufficient-evidence no-answer honesty.
  - `<untrusted_knowledge_passage>` prompt-injection boundary construction.
- **Android (`YuzinPhase32KnowledgeEngineTest.kt` + `YuzinPhase26KnowledgeIntelligenceTest.kt`):** Collection-scoped retrieval & hybrid grounding passed cleanly.
