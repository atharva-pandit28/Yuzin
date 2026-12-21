# YUZIN Phase 43 — Retrieval Architecture

## Multi-Signal Retrieval Pipeline (Reused Phase 26/32 Engine)
`HybridRagEngine.searchHybrid(...)` executes strictly over owner-scoped, approved, and published chunks (`isApprovedAndPublished && ownerId == safeOwner`):
1. Lexical BM25-inspired ranker (IDF + length-normalized TF + phrase boost).
2. Metadata & title ranker (document title, section title, author, date, keywords, domain).
3. Multilingual concept & scientific synonym ranker (English / Hindi / Hinglish + preserved acronyms/formulas).
4. Character 3-gram cosine similarity ranker.
5. Optional dense vector ranker via `EmbeddingProvider` (executed **only** when `status == AVAILABLE_VERIFIED`).
6. Reciprocal Rank Fusion (RRF) with parent-child sibling context reconstruction and owner-isolated LRU cache.

## Phase 43 Layering
- `KnowledgeChatGrounder` wraps `HybridRagEngine.searchHybrid(...)`, maps provider state into `KnowledgeCapabilityState`, and labels mode accurately as `KEYWORD_ONLY` vs `HYBRID`.
- All returned passages pass through `RetrievedContentSanitizer.wrapUntrustedBlock(...)` before entering downstream prompt context.
