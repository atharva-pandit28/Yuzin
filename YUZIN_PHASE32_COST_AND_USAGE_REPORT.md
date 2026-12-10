# YUZIN PHASE 32 — COST, QUOTA & RESOURCE USAGE REPORT

**Date:** 2026-12-10  
**Scope:** Backend & Android Knowledge Storage Quotas, Payload Bounds, Retrieval Budget Discipline, and Zero-Unexpected-Spend Safeguards.

---

## 1. Enforced Knowledge Quotas (`KnowledgeQuotaConfig`)

To protect Firestore storage, Cloud Run memory, and per-user Fair Use without introducing paid third-party vector databases:

| Resource Dimension | Default Hard Limit | Error Response on Violation |
|---|---|---|
| Single Document Size (Backend) | `15 MiB` (`15 * 1024 * 1024` bytes) | HTTP `413` / `QuotaExceededError` |
| Single HTTP JSON Ingest Body | `max(max_request_body_bytes, 2 MiB)` | HTTP `413 REQUEST_BODY_TOO_LARGE` |
| Single Document Size (Android SAF) | `50 MB` (`DocumentIngestionExtractor`) | Clean `Result.failure` before reading into memory |
| Documents per User | `100` active documents | `QuotaExceededError` |
| Collections per User | `32` collections | `QuotaExceededError` |
| Chunks per Document | `400` chunks | `QuotaExceededError` |
| Total Stored Raw Bytes per User | `50 MiB` (`50 * 1024 * 1024` bytes) | `QuotaExceededError` |

---

## 2. Retrieval & Prompt Token Budget Discipline

1. **Bounded Chunk Windows (`DocumentChunker`):** Chunks are bounded at `750` characters max (`120` overlap), preventing unbounded long passages from inflating LLM context tokens.
2. **Strict `top_k` & Excerpt Capping (`HybridRetrievalEngine` / `ReasoningStrategyEngine`):** Grounded chat injection selects only top-k ranked passages (default `top_k = 4`–`5`), penalizing redundant passages from the same document/section so context windows carry high evidence density at minimal token spend.
3. **Zero Paid Vector Infra Required:** Hybrid engine operates in zero-cost `KEYWORD_ONLY` mode by default on both Android (Room v16 + in-memory BM25/synonym/RRF) and backend (`InMemoryKnowledgeStore`, `SqliteKnowledgeStore`, or existing `FirestoreKnowledgeStore`), leaving paid/external embedding providers cleanly optional via `EmbeddingProviderInterface`.

---

## 3. Infrastructure & AI Usage Continuity

- **Production Chat Unchanged:** Android chat continues running on existing Gemini through Firebase AI Logic with no duplicate server-side Groq LLM calls triggered unless explicitly invoked.
- **No Unbounded Background Crawlers:** Live Info Sources & Document Ingestion run explicitly on user-triggered import/refresh with strict size and quota guards.
