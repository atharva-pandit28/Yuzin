# YUZIN Phase 43 — Knowledge Relationship Intelligence

## Lightweight Explainable Graph
Implemented identically in Kotlin (`KnowledgeGraphBuilder.kt`) and pure-stdlib Python (`backend/app/knowledge_intel/graph.py`) with **zero** heavyweight graph DB dependencies.

- **Node Types:** `DOCUMENT`, `TOPIC`, `SOURCE`, `CONCEPT`, `MEMORY`, `RESEARCH_RESULT`, `CLAIM`.
- **Edge Types:** `COVERS_TOPIC`, `EXTRACTED_FROM`, `MENTIONS_CONCEPT`, `SUPPORTS`, `CONTRADICTS`, `RELATES_TO_MEMORY`, `DERIVED_FROM_RESEARCH`.
- **Provenance Requirement:** Every node and edge carries non-empty `provenance`, and every edge carries a human-readable `explanation`.
- **Strict Account Isolation:** Filters documents, chunks, approved memories, and research sessions by `ownerId` before creating any node or edge.
- **Discovery Helpers:**
  - `findRelatedDocuments(snapshot, docId)` returns connected documents via `SUPPORTS` or `CONTRADICTS` edges.
  - `knowledgeGapTopics` identifies single-source topics where adding a corroborating source improves reliability.
