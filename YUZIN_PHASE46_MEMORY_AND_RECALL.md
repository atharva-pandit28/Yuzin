# Yuzin Phase 46 — Personalized Memory & Recall

## Implementation
`PersonalizedRecallAndFeedback.rankMemories(...)` (Android) and `rank_memories(...)` (Python) rank owner-scoped Phase 33 `MemoryItem` records without creating any duplicate store:
- **Scoring:** Query token overlap (`0.55`), active goal overlap (`0.15`), exponential recency decay with 45-day half-life (`0.15`), confirmed-vs-inferred boost, and layer boost (`PROJECT`, `INTERACTION`, `PROCEDURAL`).
- **Duplicate Suppression:** Deduplicates normalized memory strings and tracks `suppressedDuplicateCount`.
- **Conflict Detection:** Flags multiple conflicting confirmed memories within `language`, `style`, or `preference`.
- **Outdated Flagging:** Marks memories older than 180 days in `outdatedIds`.
- **Layer Separation:** Explicitly distinguishes personal memories from public knowledge and model interpretations.
- **Honest Embeddings State:** `semanticEmbeddingsConfigured = false`.
