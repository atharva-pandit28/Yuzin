# YUZIN Phase 43 — Unified Knowledge Intelligence Architecture

## Design Principles
- **Reuse Over Rebuild:** Builds directly on Room v16, `KnowledgeStudioManager`, `HybridRagEngine`, `MultiDocumentReasoningEngine`, `ResearchIntelligenceCoordinator`, `MemoryIntelligenceCoordinator`, and `PersonalAssistantCoordinator`.
- **Zero Duplicate Storage:** No second SQLite database and no heavyweight graph database. All Phase 43 graph, quality, and benchmark views run in memory over existing owner-scoped records.
- **Canonical 5-State Capability Contract:** `NOT_CONFIGURED`, `CONFIGURED`, `AVAILABLE`, `TEMPORARILY_UNAVAILABLE`, `FAILED`.
- **Android / Backend Parity:** Mirrors models, sanitization, graph building, quality auditing, and isolated benchmarks cleanly between Kotlin and pure-stdlib Python.

## Data Flow
1. `KnowledgeStudioManager.uiState` + `ResearchIntelligenceCoordinator.diagnostics` + owner-filtered `MemoryItem` list feed `UnifiedKnowledgeCoordinator.refresh(...)`.
2. Existing `MultiDocumentReasoningEngine.detectContradictionsAcrossDocuments(...)` surfaces cross-document conflicts.
3. `KnowledgeGraphBuilder.buildSnapshot(...)` builds the explainable relationship graph with provenance and single-source gaps.
4. `KnowledgeQualityAuditor.auditCorpus(...)` scores reliability, metadata completeness, duplicates, citation integrity, failed jobs, and fast-moving revalidation hints.
5. `KnowledgeAssistantBridge.generateSuggestions(...)` produces confirmation-gated suggestions that delegate into `PersonalAssistantCoordinator` only after explicit user confirmation.
6. `KnowledgeChatGrounder.preparePacket(...)` wraps untrusted passages in `<<<UNTRUSTED_REFERENCE>>>` tags and separates personal library facts from external research snippets.
