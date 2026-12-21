# YUZIN Phase 43 — Knowledge Quality & Freshness

## Auditor Implementation (`KnowledgeQualityAuditor.kt` & `backend/app/knowledge_intel/quality.py`)
Evaluates every owner-scoped document across:
- **Source Reliability:** Uses `SourceReliabilityTier.weight` (no popularity-as-proof heuristic).
- **Metadata Completeness:** Checks title, source, author/publisher, and publication date.
- **Recency & Revalidation:** Computes `ageYears` from publication date and flags **only** fast-moving domains (`Current Affairs`, `Cybersecurity`, `Computer Science & Programming`, `Medicine & Health Education`, `Business & Economics`) aged >= 3 years (or undated) as **revalidation candidates**.
  - Explicitly states: *"age alone does not mean it is false."*
  - Timeless domains (e.g., `History`) are **not** marked stale merely for being old.
- **Duplicate Check:** Surfaces `duplicateOfDocId`.
- **Citation Integrity:** Confirms non-empty chunks, title, and source exist.
- **Failed Ingestions:** Surfaces `PipelineJobStatus.FAILED` counts transparently.
