# YUZIN Phase 44 — Knowledge Integration

## Evidence Layer Separation (`EvidenceLayerLabel`)
Every `MultiDomainPlan` explicitly tracks which layers contributed to context:
1. `PERSONAL_MEMORY` — consent-gated owner-scoped memories only.
2. `USER_PROVIDED_DOCUMENT` — user-supplied files (when applicable).
3. `APPROVED_KNOWLEDGE` — approved, published Phase 32/43 Knowledge Library chunks only.
4. `PUBLIC_RESEARCH_SOURCE` — saved/retrieved Phase 37 research sessions.
5. `MODEL_INTERPRETATION` — reasoning/synthesis produced by the shared model.
6. `UNVERIFIED_INFORMATION` — pending or missing-evidence states.

## Preserved Guarantees
- Semantic dense embeddings remain truthfully `NOT_CONFIGURED`; keyword/BM25 + metadata + synonym + trigram RRF operates honestly without fake vectors.
- Unapproved research proposals are never treated as approved permanent knowledge.
- Private conversations are never used for training (`privateConversationTrainingEnabled = false`).
- All retrieved passages enter context through Phase 43 `RetrievedContentSanitizer.wrapUntrustedBlock(...)`.
