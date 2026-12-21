# YUZIN Phase 43 — Multi-Step Research Intelligence

## Preserved & Reused Phase 37 Engine
- `ResearchIntelligenceCoordinator.kt` and `EvidenceAndSynthesisEngine.kt` provide bounded sub-question decomposition (`MAX_SUB_QUESTIONS = 4`, `MAX_TOTAL_SOURCES = 12`), PII query redaction, retries, cancellation, and explicit adapter availability reporting.
- `UnifiedKnowledgeCoordinator` consumes `researchCoordinator.diagnostics.value.recentSessions` strictly filtered by `ownerUid == safeOwner`.

## Phase 43 Upgrades
- Research sessions and claims are represented directly as `RESEARCH_RESULT` and `CLAIM` nodes in `KnowledgeGraphBuilder`, with `CONTRADICTS` edges for `ClaimVerificationStatus.CONFLICTING` claims.
- `KnowledgeChatGrounder` separates `[SAVED EXTERNAL RESEARCH EVIDENCE]` from `[PERSONAL KNOWLEDGE LIBRARY EVIDENCE]`.
- `KnowledgeAssistantBridge` converts conflicting/unverified claims into confirmation-gated `UNANSWERED_QUESTION` suggestions and completed research into review tasks.
