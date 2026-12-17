# YUZIN PHASE 35 — PRE-IMPLEMENTATION REPOSITORY AUDIT

**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`, `namespace = "com.example"`)  
**Phase:** Phase 35 — Agent Intelligence & Action Orchestration  
**Audit Method:** Direct inspection of actual Kotlin & Python source files, Room schema, Navigation Shell, Studio screens, backend routes, and test suites (never relying on historical summaries alone).

---

## 1. Audited Architecture & Actual Verified State

### 1.1 Backend (`backend/app/`)
- **Entrypoint & Dependency Wiring (`backend/app/main.py`):**
  - `build_dispatcher()` wires `SecurityStorageBundle`, Firebase Auth/App Check verifiers, `ConversationOrchestrator`, `GroqProviderAdapter`, `EvaluationEngine`, `KnowledgeEngine`, `MemoryEngine`, and `ConversationIntelligenceEngine`.
- **Request Dispatch & Security (`backend/app/api/dispatcher.py`, `backend/app/api/fastapi_app.py`):**
  - Enforces Firebase ID token verification, Firebase App Check verification, rate limiting, quota reservations, owner binding, and `delete_account_security_records(uid)` across all subsystems.
  - Existing route groups: `/health`, `/ready`, `/v1/providers`, `/v1/usage`, `/v1/account/security-data`, `/v1/conversations/generate|stream`, `/v1/evaluations/*`, `/v1/knowledge/*`, `/v1/memory/*`, `/v1/conversation-intel/*`.
  - **Gap:** No `backend/app/agent/` package or `/v1/agent/*` endpoints exist yet.
- **Storage (`backend/app/storage/interfaces.py`):**
  - `SecurityStorageBundle` holds `rate_limit_store`, `usage_quota_store`, `ownership_store`, plus subsystem stores (`eval_history_store`, `eval_policy_store`, `knowledge_store`, `memory_store`).
- **Python Runtime Constraint Verified:**
  - Container runs pure Python stdlib without `fastapi`, `httpx`, `uvicorn`, or `firebase_admin` pip wheels. All Phase 35 backend code and tests must use **pure Python stdlib** so verification executes directly under `python3 -m unittest`.

### 1.2 Android Action & Companion Subsystems (`app/src/main/java/com/example/`)
- **Existing Action Layer (`domain/action/`):**
  - `ActionModels.kt`: Defines 13 `ActionType`s (`SET_TIMER`, `MANAGE_TIMER`, `SET_ALARM`, `CREATE_NOTE`, `MANAGE_NOTE`, `MANAGE_TASK`, `OPEN_APP`, `OPEN_URL`, `SEARCH_WEB`, `SHARE_TEXT`, `VIEW_CALENDAR`, `CREATE_REMINDER`, `MANAGE_REMINDER`), 5 `ActionStatus` states, `ActionRequest`, `ExecutionResult`.
  - `ActionRegistry.kt`: Lists definitions & examples; `isConfirmationRequired` returns `true` for `SHARE_TEXT`, `MANAGE_TASK(DELETE)`, `MANAGE_NOTE(DELETE)`, `MANAGE_REMINDER(CANCEL|DELETE)`.
  - `ActionParser.kt`: 1,026-line deterministic multilingual (English / Hindi / Hinglish) parser supporting single-action detection.
  - `ActionExecutor.kt`: Executes all 13 `ActionType`s natively via `YuzinRepository`, `ProactiveManager`, `Phase28_7StateStore`, `AppLauncherHelper`, Android intents, and `CalendarContract` with a 4,000 ms owner-scoped deduplication cache.
- **Contacts (`domain/contacts/ContactLookupService.kt`):**
  - Local `READ_CONTACTS` resolver with single/multiple disambiguation, manual phone validation, and `ACTION_DIAL` handoff (never direct `CALL_PHONE`).
- **Knowledge, Memory, Conversation & Production Chat:**
  - `ConversationEngine.kt` routes active production chat via `GeminiApiService` (Firebase AI Logic) and integrates Phase 32 (`SemanticKnowledgeRetriever` / `HybridRagEngine`), Phase 33 (`ContextualMemoryRetriever` / `MemoryIntelligenceCoordinator`), and Phase 34 (`ConversationIntelligenceEngine`).
  - `AppDatabase.kt` is pinned at **Room v16** with 25 entities.
- **ViewModel & UI (`YuzinViewModel.kt`, `ChatScreen.kt`, `ChatContextualCards.kt`, `AdvancedStudioScreen.kt`, `YuzinNavigationShell.kt`):**
  - `YuzinViewModel` currently manages single `_pendingAction` confirmation (`confirmPendingAction`, `cancelPendingAction`), `_pendingContactResolution`, `_pendingFollowUpSuggestion`, active voice/TTS (`SpeechAnnouncementCoordinator`, `SpeechRecognitionService`, `TextToSpeechService`), and owner-change/deletion resets (`cancelWorkAndResetTransientStateOnOwnerChange()`, `deleteAccountAndData()`).
  - `AdvancedStudioModels.kt` enforces 5 `StudioSection` tabs (`OVERVIEW`, `KNOWLEDGE`, `TRAINING`, `EVALUATION`, `DIAGNOSTICS`) validated by `YuzinPhase28_8AdvancedStudioConsolidationTest`. Sub-workspaces (`Memory Intelligence`, `Conversation & Emotion Intel`) are added as `StudioWorkspaceEntryCard` entries on `AdvancedStudioScreen` and routed cleanly in `YuzinNavigationShell`.

---

## 2. Verified Gaps Driving Phase 35 Scope

1. **No Unified Intent Classification Layer:** Cannot cleanly classify between `GENERAL_CONVERSATION`, `INFORMATION_REQUEST`, `KNOWLEDGE_RETRIEVAL`, `MEMORY_RECALL`, `ACTION_REQUEST`, `MULTI_STEP_TASK`, `CLARIFICATION_REQUIRED`, and `UNSUPPORTED_REQUEST` with confidence gating and conservative clarification fallback.
2. **No Bounded Multi-Step Task Planner:** Single-action `ActionParser` cannot decompose multi-step workflows (e.g., searching notes/knowledge/memory, creating tasks/notes, setting timers/reminders), track step dependencies, or enforce step/timeout/retry bounds.
3. **No 12-State Execution Lifecycle & Auditable Trace:** Current `ActionStatus` has only 5 states; lacks `CREATED`, `CLASSIFYING`, `PLANNING`, `AWAITING_CONFIRMATION`, `READY`, `RUNNING`, `PAUSED`, `COMPLETED`, `PARTIALLY_COMPLETED`, `FAILED`, `CANCELLED`, `TIMED_OUT` and redacted execution audit trails.
4. **No Risk-Tiered Confirmation & Anti-Bypass Safety Engine:** Lacks `LOW`/`MEDIUM`/`HIGH` risk modeling, single-use owner/task/action-bound confirmation tokens, anti-stale/anti-reuse enforcement, anti-self-approval (`proposedByModel`), and rich confirmation modal details (what happens, target/data, reversibility, decline behavior).
5. **No Centralized Agent UI or Studio Diagnostics Workspace:** Chat UI lacks a compact inline active-task/step progress & confirmation card, and Advanced Studio lacks a live Agent Intelligence & Action Orchestration diagnostics screen.

---

## 3. Preservation & Non-Regression Contracts

- Keep **Room v16** unchanged (zero schema version bump needed; agent state uses clean domain/in-memory stores + existing `ActionHistoryItem` Room table where single actions record).
- Preserve active Gemini Firebase AI Logic chat routing (`ConversationEngine` -> `GeminiApiService`) and Phase 32 / 33 / 34 pipelines.
- Preserve existing `SpeechRecognitionService`, `TextToSpeechService`, and `SpeechAnnouncementCoordinator`.
- Keep all 13 `ActionType`s, `ActionParser`, `ActionExecutor`, and single-action `_pendingAction` flows backward-compatible with all existing tests.
- Keep `StudioSection` strictly at 5 tabs in `AdvancedStudioModels.kt`.
- Keep Firebase Auth + App Check + account ownership isolation (`delete_account_security_records` on backend, `cancelWorkAndResetTransientStateOnOwnerChange` + `deleteAccountAndData` on Android) intact across all new Phase 35 state.
