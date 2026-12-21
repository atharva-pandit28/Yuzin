# YUZIN Phase 43 — Semantic & Hybrid Capability Verification

## Truthful Current State
- **Production Default Embedding Provider:** `UnconfiguredEmbeddingProvider`
- **Canonical State:** `NOT_CONFIGURED` (`EMBEDDING_PROVIDER_NOT_CONFIGURED`)
- **Active Production Retrieval Mode:** `KEYWORD_ONLY` (BM25 + Metadata + Synonyms + Character 3-gram RRF)
- **Fake/Hash Dense Vectors:** **None** (strictly prohibited and absent)
- **Paid Embedding Services Added:** **None**

## Verified Hybrid Path (Unit Test)
In `YuzinPhase43KnowledgeIntelTest.hybridRetrievalHonestlyDistinguishesKeywordVsVerifiedProvider`:
- With `UnconfiguredEmbeddingProvider`, diagnostics truthfully report `EMBEDDING_PROVIDER_NOT_CONFIGURED`.
- With a real test-scoped vector `EmbeddingProvider` returning `AVAILABLE_VERIFIED`, `HybridRagEngine` invokes `embedQuery` + `embedPassage`, computes cosine similarity, ranks the semantically aligned document first, and excludes cross-owner chunks.
- In `KnowledgeBenchmarkRunner` (Android & Python), `semanticMetricAvailable` is explicitly `false` when no live embedding provider is configured.
