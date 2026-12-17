# YUZIN PHASE 37: SOURCE-LEVEL ARCHITECTURE & CAPABILITY AUDIT

**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Audit Date:** 2026-12-14  
**Scope:** Backend (`backend/app/`) & Android (`app/src/main/java/com/example/`)  

---

## 1. Executive Summary

Direct source inspection across Yuzin's Android and Python FastAPI backend layers confirms that Yuzin currently has an initial Phase 25–28 research foundation on Android (`domain/research/`) and a `WebResearchHook` Protocol stub on the backend (`backend/app/services/extensions.py`), alongside solid Phase 32 Knowledge Engine, Phase 33 Memory Intelligence, Phase 34 Emotional & Conversation Intelligence, Phase 35 Agent Orchestration, and Phase 36 Model Orchestration.

Phase 37 must elevate this foundation into a full, bounded, verifiable, provider-independent **Research Intelligence & Grounded Web Retrieval Engine** across both layers without altering Room v16, without removing Gemini Firebase AI Logic as active production conversation routing, without introducing paid search APIs or unapproved credentials, and without fabricating live web access when unconfigured or offline.

---

## 2. Verified Current State by Component

### 2.1 Android Research Layer (`app/src/main/java/com/example/domain/research/`)
| File | What Exists Today | Verified Gaps for Phase 37 |
|---|---|---|
| `ResearchSource.kt` | `SourceAuthorityTier`, `RecencyStatus`, `VerificationConfidence`, `ResearchSource`, `ResearchStatus`, `ResearchMode`, `ResearchVerificationReport`, `ResearchResult`. | Lacks structured `ClaimEvidenceRecord` (per-claim supporting vs. contradicting source IDs, fact/interpretation/estimate/opinion typing, `SUPPORTED`/`PARTIALLY_SUPPORTED`/`CONFLICTING`/`UNVERIFIED`/`OUTDATED`/`INSUFFICIENT_EVIDENCE` status), granular progress phases (`Researching`, `Reviewing sources`, `Comparing evidence`, `Preparing findings`, `Partially completed`), explicit Knowledge ingestion proposal models, and latency/usage diagnostics. |
| `ResearchProvider.kt` | `ResearchProvider` interface + `ResearchQueryClassifier` heuristic (`shouldResearch`). | Heuristic matches keywords and skips casual greetings, but has no domain decomposition integration, no confidence score, no fact-verification / comparison / historical / multi-source type output, and no adapter capability/availability reporting. |
| `ResearchPlanner.kt` | 11 `ResearchDomain` values, 5 `RetrievalStrategy` values, follow-up topic reuse via `extractRecentVerifiedSources`, sub-question decomposition. | Does not filter unrelated private memories before building retrieval queries, lacks retrieval caching/dedup keys, and does not enforce bounded max-steps/max-sources/deadline budgets across retrieval adapters. |
| `SourceEvaluationEngine.kt` | URL validation (blocks `http://`, `localhost`, loopback, link-local, RFC1918 private IPs, `example.*`, `.local`), authority tier scoring, recency scoring, conflict/allegation token detection. | Does not quarantine/sanitize **prompt-injection instructions** embedded inside retrieved snippets/titles/excerpts, does not check publication vs. retrieval timestamps separately, lacks corroboration diversity checks, and lacks citation fabrication verification. |
| `ResearchCoordinator.kt` | Single pass calling optional `externalProvider` then `geminiApiService.generateContentWithDiagnostics(..., enableSearch = true)`. | No cancellation handle (`Job` / `cancelResearch`), no in-flight duplicate query coalescing or bounded TTL cache, no bounded retries/timeout orchestration, no pluggable `SourceRetrievalAdapter` layer (Knowledge Library + Curated Reference + Gemini Grounding + Public Web Slot + Official Docs + User Document), and no Research-to-Knowledge approval queue. |

### 2.2 Backend (`backend/app/`)
| Component | Verified State |
|---|---|
| `services/extensions.py` | Only defines an empty `WebResearchHook` Protocol. **Zero backend research implementation exists.** |
| `knowledge/engine.py` & `knowledge/models.py` | Complete Phase 32 `KnowledgeEngine` with `_INJECTION_PATTERNS`, document ingestion, versioning, chunking, hybrid retrieval, citations, and `delete_user_knowledge(uid)`. Ready to accept explicitly approved `EXTERNAL_RESEARCH` knowledge entries with URL/publication/retrieval metadata. |
| `memory/engine.py` | Owner-isolated Phase 33 approved memory engine; must remain strictly separated from external queries and from Knowledge Engine storage. |
| `conversation_intel/engine.py` | Phase 34 `ConversationIntelligenceEngine` with emotion cues, tone/style/length adaptation, multilingual detection, and user correction handling. |
| `agent/registry.py`, `agent/executor.py`, `agent/engine.py` | Phase 35 bounded orchestrator (`MAX_PLAN_STEPS=5`) with `knowledge.search`, `knowledge.grounded_query`, `memory.search`, `conversation.analyze`, `conversation.summarize`. **No `research.investigate` tool is registered yet.** |
| `providers/registry.py` & `providers/routing.py` | Phase 36 centralized `ProviderCapabilityRegistry` & `TaskRoutingPolicyEngine` with `allow_automatic_switching = False`. |
| `api/dispatcher.py` | Handles `/v1/providers`, `/v1/usage`, `/v1/account/security-data`, `/v1/conversations/*`, `/v1/evaluations/*`, `/v1/knowledge/*`, `/v1/memory/*`, `/v1/conversation-intel/*`, `/v1/agent/*`, `/v1/orchestration/*`. **No `/v1/research/*` routes exist yet.** |

### 2.3 Android Agent, UI, Storage & Security
- **Agent (`AgentToolRegistry.kt`, `AgentExecutionEngine.kt`)**: Contains 16 tools (`YuzinPhase35AgentOrchestrationTest` asserts `size >= 15`). Needs `research.investigate` registered as a `LOW`-risk bounded read-only tool cleanly without disturbing existing ActionType or confirmation rules.
- **Chat UI (`ChatMessageBubble.kt`, `ChatStreamingIndicator.kt`, `ChatMessageList.kt`, `ChatScreen.kt`)**: Displays `Web grounded` badge and clickable `Sources` URLs (`SourceEvaluationEngine.isSafeOpenableUrl`). Needs compact active research progress indicator (`Researching` -> `Reviewing sources` -> `Comparing evidence` -> `Preparing findings`) with Cancel button, completed/partial/failed research badge, expandable claim/evidence verification details, and explicit user button to propose verified findings into the Knowledge Library.
- **Advanced Studio (`AdvancedStudioScreen.kt`, `YuzinNavigationShell.kt`)**: Must preserve the 5-tab `StudioSection` top bar (`YuzinPhase28_8AdvancedStudioConsolidationTest`) and add a dedicated `StudioResearchIntelScreen` route (`YuzinDestination.RESEARCH_INTEL`) via `StudioWorkspaceEntryCard`.
- **Database (`YuzinDatabase.kt`)**: Remains pinned at **Room v16**. No schema migration is required or permitted for Phase 37.
- **Runtime Container Environment**: Verified `fastapi`, `httpx`, `uvicorn`, `firebase_admin`, and `pytest` are absent in offline Python container; all new backend code must remain 100% pure Python stdlib runnable via `python3 -m unittest`.

---

## 3. Preservation Guarantees Confirmed
1. `GeminiApiService` via Firebase AI Logic remains active for production Android conversation.
2. Groq backend integration and Phase 36 `TaskRoutingPolicyEngine` (`allowAutomaticSwitching = false`) remain intact.
3. Room database stays at `version = 16`.
4. Voice/TTS pipeline, timers/alarms/reminders/notes/tasks/contacts, Firebase Auth, App Check, account ownership checks, and Yuzin launcher icon remain intact.
5. No live benchmark numbers, URLs, dates, authors, or search availability will ever be fabricated.
