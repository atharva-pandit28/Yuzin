# YUZIN Phase 43 — Evidence & Citation Integrity

## Citation Rules Enforced
1. **Strict Retrieved-Chunk Verification:** `KnowledgeChatGrounder` accepts `StructuredKnowledgeCitation` objects **only** if `cit.chunkId` is present in the retrieved `matches` set for the current query.
2. **No Fabricated Provenance:** Missing authors, dates, or URLs are left blank/`null` rather than invented.
3. **Conflict Transparency:** `MultiDocumentReasoningEngine.detectContradictionsAcrossDocuments(...)` feeds both `KnowledgeChatGrounder` (instructing Yuzin to present both views) and `KnowledgeGraphBuilder` (`CONTRADICTS` edges).
4. **Honest Abstention:** Empty or low-relevance results trigger `hasSufficientEvidence = false` and an explicit insufficient-evidence prefix/benchmark pass (`held_insufficient_quantum_recipe`).
5. **Cross-Language & Benchmark Verification:** Citation integrity achieved `100%` on both `DEV` and `HELD_OUT` synthetic benchmark splits.
