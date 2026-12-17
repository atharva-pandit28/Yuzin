# YUZIN PHASE 37: RESEARCH INTELLIGENCE ARCHITECTURE

**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** 37 — Research Intelligence & Grounded Web Retrieval  
**Date:** 2026-12-14  

---

## 1. Architectural Goals & Layer Separation

Phase 37 separates Yuzin's intelligence responsibilities cleanly across four distinct boundaries without merging them:

1. **Conversation History** — stores active chat turns and conversational continuity.
2. **Knowledge Engine (Phase 32)** — stores curated and user-approved documents with chunk provenance; queried via `KnowledgeLibrarySourceAdapter` (`KnowledgeEngine` on backend, `SemanticKnowledgeRetriever` on Android).
3. **Memory Intelligence (Phase 33)** — stores user-approved personal facts and preferences with strict owner isolation (`ownerUid`); private personal memories are scrubbed/redacted prior to constructing any external research query.
4. **Research Intelligence (Phase 37)** — detects external verification intent, decomposes queries into bounded sub-questions, retrieves across pluggable adapters, sanitizes untrusted text, scores source quality, extracts claim-level verification records, synthesizes strictly cited findings, and surfaces explicit uncertainty.

```
User Query ─▶ ConversationEngine / Dispatcher
                 │
                 ├── Intent & Planning (ResearchPlanner / ResearchIntentAnalyzer)
                 │     ├─ Casual / Device Action / Static Conceptual ─▶ Model / Action Flow
                 │     └─ External / Verification / Comparison / Research ─▶
                 │
                 ├── Privacy Scrubbing (sanitizeExternalQuery / sanitize_external_query)
                 │
                 ├── Bounded Adapter Retrieval (ResearchIntelligenceCoordinator / Engine)
                 │     ├─ KnowledgeLibrarySourceAdapter (Phase 32 RAG)
                 │     ├─ CuratedReferenceSourceAdapter (Explicit curated snapshots)
                 │     ├─ GeminiGroundingSourceAdapter (Firebase AI Logic Web Grounding)
                 │     ├─ PublicWebSearchSlotAdapter (Injectable slot; honest when unconfigured)
                 │     ├─ OfficialDocsConnectorAdapter (Connector slot; honest when unconfigured)
                 │     └─ UserSuppliedSourceAdapter (Explicit user-supplied passages/URLs)
                 │
                 ├── Quality & Sanitization (SourceSanitizer, SourceEvaluationEngine, quality.py)
                 ├── Claim & Evidence Synthesis (EvidenceAndSynthesisEngine, evidence.py, synthesis.py)
                 ├── Verification & Citation Guard (valid indices only, zero fabricated URLs)
                 └── Approval Gate ─▶ KnowledgeIngestionProposal ─▶ Phase 32 Knowledge Library
```

---

## 2. Backend Module Inventory (`backend/app/research/`)

| File | Responsibility |
|---|---|
| `models.py` | Lifecycle states, `ClaimVerificationStatus` (`SUPPORTED`, `PARTIALLY_SUPPORTED`, `CONFLICTING`, `UNVERIFIED`, `OUTDATED`, `INSUFFICIENT_EVIDENCE`), `StatementType`, `SourceType`, evidence/claim/session/proposal dataclasses, and `ResearchBounds`. |
| `intent.py` | `ResearchIntentAnalyzer` classifying 9+ research categories, computing heuristic confidence, determining `needs_external_retrieval`, and decomposing into <= 4 sub-questions. |
| `retrieval.py` | `BaseResearchAdapter`, `KnowledgeLibraryAdapter`, `CuratedReferenceAdapter`, `PublicWebSearchSlotAdapter`, `OfficialDocsConnectorAdapter`, `UserSuppliedSourceAdapter`, URL validation, prompt-injection sanitizer. |
| `quality.py` | `SourceQualityAssessor` computing domain tier, publication vs. retrieval timestamps, relevance, recency, and conflict-of-interest risk. |
| `evidence.py` | `EvidenceAnalyzer` extracting `ClaimRecord` entries, tracking supporting vs. contradicting source IDs, detecting conflicts and outdatedness, and attributing `FACT` / `INTERPRETATION` / `ESTIMATE` / `OPINION`. |
| `synthesis.py` | `ResearchSynthesizer` generating inline `[n]` citation responses and rejecting invalid citation indices. |
| `orchestrator.py` | `ResearchIntelligenceEngine` managing bounded retries, deadlines, TTL cache, cooperative cancellation, lifecycle callbacks, and user-approved Knowledge ingestion proposals. |
| `evaluation.py` | `ResearchEvaluationEngine` with isolated 15-case `research-dev-v1` and 15-case `research-heldout-v1` offline suites. |

Wired into:
- `backend/app/agent/` (`research.investigate` registered tool in Phase 35 bounded orchestrator)
- `backend/app/api/dispatcher.py` (`/v1/research/status`, `/v1/research/diagnostics`, `/v1/research/investigate`, `/v1/research/cancel`, `/v1/research/proposals`, `/v1/research/proposals/propose`, `/v1/research/proposals/approve`, `/v1/research/evaluate/datasets`, `/v1/research/evaluate`)
- `backend/app/main.py`

---

## 3. Android Module Inventory (`app/src/main/java/com/example/`)

| File | Role |
|---|---|
| `domain/research/ResearchIntelligenceModels.kt` | Lifecycle enum (`IDLE`, `RESEARCHING`, `REVIEWING_SOURCES`, `COMPARING_EVIDENCE`, `PREPARING_FINDINGS`, `COMPLETED`, `PARTIALLY_COMPLETED`, `FAILED`, `CANCELLED`), claim/source/proposal/diagnostics models, `ResearchEngineBounds`. |
| `domain/research/SourceRetrievalAdapters.kt` | `SourceSanitizer` + 6 pluggable `ResearchSourceAdapter` implementations. |
| `domain/research/EvidenceAndSynthesisEngine.kt` | Source quality scoring, claim extraction, conflict/outdated analysis, citation-validated Markdown synthesis. |
| `domain/research/ResearchIntelligenceCoordinator.kt` | Bounded async coordinator, cooperative cancellation, TTL cache, lifecycle StateFlow (`activeUiState`, `diagnostics`), owner isolation (`clearOwnerState`), Knowledge proposal gate (`KnowledgeStudioManager` + `LiveConnectorRegistry`). |
| `domain/research/ResearchEvaluationAdapter.kt` | 15-case `research-dev-v1` and 15-case `research-heldout-v1` offline benchmarks. |
| `domain/agent/AgentToolRegistry.kt` & `AgentExecutionEngine.kt` | Registers and executes bounded `research.investigate` tool (`LOW` risk, read-only). |
| `domain/ai/ConversationEngine.kt` & `ui/viewmodel/YuzinViewModel.kt` | Emits real-time `onResearchLifecycleUpdate` stages, records chat grounded sessions, exposes `cancelActiveResearch()`, `proposeResearchToKnowledgeLibrary()`, `approveResearchProposal()`, `runResearchEvaluation()`. |
| `ui/screens/chat/ChatMessageBubble.kt`, `ChatStreamingIndicator.kt`, `ChatMessageList.kt`, `ChatScreen.kt` | Displays active research stage pill + Cancel button, `Unverified / Unavailable` state, expandable source list (`View all`/`Show fewer`), and `Save to Knowledge Library` proposal CTA. |
| `ui/screens/studio/StudioResearchIntelScreen.kt`, `ui/screens/settings/AdvancedStudioScreen.kt`, `ui/navigation/YuzinNavigationShell.kt` | Dedicated Research Intelligence diagnostics route (`YuzinDestination.RESEARCH_INTEL`) while preserving the 5-tab `StudioSection` top bar. |

---

## 4. Preserved Platform Guarantees

- Room database remains unchanged at **v16** (`AppDatabase` / `YuzinDatabase.kt`).
- Active production conversation routing stays on **Firebase AI Logic (`GeminiApiService`)**.
- Phase 36 Model Orchestration keeps `allowAutomaticSwitching = false`.
- Voice pipeline (`SpeechRecognizer`, `TextToSpeechService`), timers, alarms, reminders, notes, tasks, contacts, Firebase Auth, App Check, and launcher icon remain untouched.
