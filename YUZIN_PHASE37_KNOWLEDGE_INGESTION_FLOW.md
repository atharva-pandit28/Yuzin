# YUZIN PHASE 37: KNOWLEDGE INGESTION FLOW (APPROVAL-GATED)

**Components:** `ResearchIntelligenceCoordinator` + `LiveConnectorRegistry` + `KnowledgeStudioManager` (Android); `ResearchIntelligenceEngine` + `KnowledgeEngine` (Backend)

---

## 1. Strict Separation Guarantee

Research retrieval NEVER writes unreviewed external web snippets automatically into the Phase 32 Knowledge Library or Phase 33 Memory Intelligence:
- Retrieved web/reference snippets live inside ephemeral `ResearchTaskSession` records (and message citations).
- Storing verified findings permanently requires an explicit **two-step user approval flow**:
  1. **Propose** (`proposeResearchToKnowledgeLibrary(...)` / `POST /v1/research/proposals/propose`) — validates safe openable source URLs (`SourceEvaluationEngine.isSafeOpenableUrl`), captures `citationCount`, `retrievedAtMs`, and `publishedAt`, and creates a `KnowledgeIngestionProposal` in `PENDING_REVIEW` state owned by `ownerUid`.
  2. **Approve or Reject** (`approveResearchProposal(proposalId, approved)` / `POST /v1/research/proposals/approve`) — verifies `existing.ownerUid == cleanOwner` (`SecurityException` on mismatch).
     - If rejected (`approved = false`), sets state to `REJECTED` with zero Knowledge Library writes.
     - If approved (`approved = true`), validates the payload through `LiveConnectorRegistry.validateCandidateBeforeStorage(..., ownerApprovedExplicitly = true)` before calling `KnowledgeStudioManager.ingestBytes(...)` (Android) or `KnowledgeEngine.ingest_document(...)` (backend).

---

## 2. Explicit Origin & Provenance Metadata

Approved research notes are stored as Markdown documents (`DatasetFormat.MARKDOWN`) tagged with explicit external provenance:
- `provenance = "EXTERNAL_RESEARCH | retrievedAtMs=<epoch> | citations=<n>"`
- `authorOrPublisher = "Yuzin Research Intelligence"`
- `license = "User-Approved Research"`
- `privacyClassification = PrivacyClassification.PUBLIC_OPEN`
- `publicationDate = existing.publishedAt` (kept null if unreported; never conflated with `retrievedAtMs`).

Both Android (`StudioResearchIntelScreen`) and API consumers (`/v1/research/proposals`) surface pending proposals with Approve/Reject controls (`48.dp` accessible touch targets) and link saved documents cleanly to `ingestedDocId`.
